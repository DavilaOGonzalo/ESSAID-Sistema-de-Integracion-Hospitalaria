import React, { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';

const ROOT = '/api/admin/hospital-catalog/';
const NOMBRES = {
  'HOSPITAL-1': 'Hospital Nacional Arzobispo Loayza',
  'HOSPITAL-2': 'Hospital Nacional Cayetano Heredia',
  'HOSPITAL-3': 'Hospital Nacional Dos de Mayo',
};
const RECURSOS = ['medicos', 'asignaciones', 'sedes', 'servicios'];
const DIAS_SEMANA = [
  ['MONDAY', 'Lun'], ['TUESDAY', 'Mar'], ['WEDNESDAY', 'Mié'],
  ['THURSDAY', 'Jue'], ['FRIDAY', 'Vie'], ['SATURDAY', 'Sáb'], ['SUNDAY', 'Dom'],
];

async function obtenerCatalogo(hospital) {
  const datos = {};
  let obsoleto = false;
  // The first catalog request can provision this admin's federated Keycloak
  // identity. Fetch sequentially to avoid racing that one-time operation.
  for (const recurso of RECURSOS) {
    const respuesta = await api(`${ROOT}${hospital}/${recurso}/`);
    datos[recurso] = respuesta.data || [];
    obsoleto ||= Boolean(respuesta.stale);
  }
  return { datos, obsoleto };
}

export default function ProfesionalesPage({ hospitales = [], cuentas = [] }) {
  const [hospital, setHospital] = useState('');
  const [medico, setMedico] = useState('');
  const [servicio, setServicio] = useState('');
  const [sede, setSede] = useState('');
  const [consultorio, setConsultorio] = useState('');
  const [diasAtencion, setDiasAtencion] = useState([]);
  const [horaInicio, setHoraInicio] = useState('09:00');
  const [horaFin, setHoraFin] = useState('13:00');
  const [duracionCita, setDuracionCita] = useState('30');
  const [catalogo, setCatalogo] = useState({ medicos: [], asignaciones: [], sedes: [], servicios: [] });
  const [obsoleto, setObsoleto] = useState(false);
  const [cargando, setCargando] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');
  const [mensaje, setMensaje] = useState('');

  const hospitalesDisponibles = useMemo(() => hospitales.filter((item) => item.activo && NOMBRES[item.sourceHospital])
    .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es')), [hospitales]);
  const medicosDisponibles = useMemo(() => cuentas.filter((item) => item.rol === 'medico'
    && item.estado === 'Activa' && item.tiene_cuenta && item.accountId
    && item.cmp?.trim() && item.especialidad?.trim())
    .sort((a, b) => `${a.apellido} ${a.nombre}`.localeCompare(`${b.apellido} ${b.nombre}`, 'es')), [cuentas]);
  const sedesDisponibles = catalogo.sedes.filter((item) => item.active !== false);
  const sedeActual = sedesDisponibles.find((item) => String(item.id) === sede);
  const consultorios = sedeActual?.rooms || [];
  const asignacionesActuales = useMemo(() => {
    const medicosPorSujeto = new Map(catalogo.medicos.map((item) => [item.subject, item]));
    return catalogo.asignaciones.map((item) => ({ ...item, medicoESSAID: medicosPorSujeto.get(item.subject) }));
  }, [catalogo]);

  async function cargarCatalogo(codigo = hospital) {
    if (!codigo) return;
    setCargando(true);
    setError('');
    try {
      const resultado = await obtenerCatalogo(codigo);
      setCatalogo(resultado.datos);
      setObsoleto(resultado.obsoleto);
    } catch (fallo) {
      setError(fallo.message);
    } finally {
      setCargando(false);
    }
  }

  useEffect(() => {
    setMedico(''); setServicio(''); setSede(''); setConsultorio(''); setMensaje(''); setError('');
    setCatalogo({ medicos: [], asignaciones: [], sedes: [], servicios: [] });
    setObsoleto(false);
    if (!hospital) return undefined;
    let activa = true;
    setCargando(true);
    obtenerCatalogo(hospital)
      .then((resultado) => {
        if (!activa) return;
        setCatalogo(resultado.datos);
        setObsoleto(resultado.obsoleto);
      })
      .catch((fallo) => { if (activa) setError(fallo.message); })
      .finally(() => { if (activa) setCargando(false); });
    return () => { activa = false; };
  }, [hospital]);

  async function habilitar(evento) {
    evento.preventDefault();
    const perfil = medicosDisponibles.find((item) => String(item.accountId) === medico);
    const servicioElegido = catalogo.servicios.find((item) => String(item.id) === servicio && item.active !== false);
    const sedeElegida = sedesDisponibles.find((item) => String(item.id) === sede);
    if (!perfil || !servicioElegido || !sedeElegida || !consultorios.some((item) => String(item.id) === consultorio)
      || diasAtencion.length === 0 || !horaInicio || !horaFin || horaInicio >= horaFin) {
      setError('Selecciona médico, servicio, sede, consultorio y un horario válido con al menos un día.');
      return;
    }
    setGuardando(true); setError(''); setMensaje('');
    let medicoYaRegistrado = Boolean(catalogo.medicos.find((item) => String(item.accountId) === medico));
    try {
      let medicoHospital = catalogo.medicos.find((item) => String(item.accountId) === medico);
      if (!medicoHospital) {
        const creado = await api(`${ROOT}${hospital}/medicos/`, {
          method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ accountId: perfil.accountId, active: true }),
        });
        medicoYaRegistrado = true;
        medicoHospital = { id: creado.data?.id, subject: creado.data?.subject, accountId: perfil.accountId, active: true };
        if (!medicoHospital.id) throw new Error('El hospital no confirmó el registro del profesional. Actualiza el catálogo antes de continuar.');
      } else if (!medicoHospital.active) {
        await api(`${ROOT}${hospital}/medicos/${medicoHospital.id}/`, {
          method: 'PUT', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ accountId: perfil.accountId, active: true }),
        });
      }

      const room = consultorios.find((item) => String(item.id) === consultorio);
      const duplicada = catalogo.asignaciones.some((item) => item.subject === medicoHospital.subject
        && item.serviceCode === servicioElegido.code && item.site === sedeElegida.name && item.room === room.name);
      if (duplicada) {
        setMensaje('El profesional ya estaba habilitado para ese servicio, sede y consultorio.');
      } else {
        await api(`${ROOT}${hospital}/asignaciones/`, {
          method: 'POST', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ doctorId: medicoHospital.id, serviceId: servicioElegido.id, roomId: room.id }),
        });
        setMensaje(`${perfil.nombre} ${perfil.apellido} quedó habilitado en ${NOMBRES[hospital]}.`);
      }
      const agenda = await api(`${ROOT}${hospital}/horarios-generar/`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          doctorSubject: medicoHospital.subject,
          serviceCode: servicioElegido.code,
          daysOfWeek: diasAtencion,
          startTime: `${horaInicio}:00`,
          endTime: `${horaFin}:00`,
          slotMinutes: Number(duracionCita),
        }),
      });
      setMensaje(`${perfil.nombre} quedó habilitado y se generaron ${agenda.data?.generated ?? 0} fechas de atención del ${agenda.data?.from} al ${agenda.data?.through}.`);
      await cargarCatalogo(hospital);
    } catch (fallo) {
      setError(medicoYaRegistrado
        ? `${fallo.message} El perfil del médico ya está registrado; vuelve a intentarlo para completar su asignación.`
        : fallo.message);
    } finally {
      setGuardando(false);
    }
  }

  return <section className="admin-content catalog-page">
    <div className="page-heading"><div>
      <p className="eyebrow">GESTIÓN DE PERSONAL</p>
      <h1>Habilitar profesionales</h1>
      <p className="heading-copy">Vincula una cuenta médica activa con los servicios y consultorios de cada hospital.</p>
    </div></div>

    <form className="table-card professional-form" onSubmit={habilitar}>
      <div className="table-heading"><div><h2>Nueva habilitación</h2><p>El nombre, CMP y especialidad se verifican desde el perfil ESSAID.</p></div></div>
      <div className="professional-fields">
        <label>Hospital<select required value={hospital} onChange={(event) => setHospital(event.target.value)}>
          <option value="">Selecciona un hospital</option>
          {hospitalesDisponibles.map((item) => <option key={item.sourceHospital} value={item.sourceHospital}>{item.nombre || NOMBRES[item.sourceHospital]}</option>)}
        </select></label>
        <label>Profesional<select required value={medico} onChange={(event) => setMedico(event.target.value)} disabled={!hospital || cargando}>
          <option value="">Selecciona un médico</option>
          {medicosDisponibles.map((item) => <option key={item.accountId} value={item.accountId}>{item.nombre} {item.apellido} · CMP {item.cmp} · {item.especialidad}</option>)}
        </select></label>
        <label>Servicio<select required value={servicio} onChange={(event) => setServicio(event.target.value)} disabled={!hospital || cargando}>
          <option value="">Selecciona un servicio</option>
          {catalogo.servicios.filter((item) => item.active !== false).map((item) => <option key={item.id} value={item.id}>{item.name}{item.specialty ? ` · ${item.specialty}` : ''}</option>)}
        </select></label>
        <label>Sede<select required value={sede} onChange={(event) => { setSede(event.target.value); setConsultorio(''); }} disabled={!hospital || cargando}>
          <option value="">Selecciona una sede</option>
          {sedesDisponibles.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
        </select></label>
        <label>Consultorio<select required value={consultorio} onChange={(event) => setConsultorio(event.target.value)} disabled={!sede || cargando}>
          <option value="">Selecciona un consultorio</option>
          {consultorios.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
        </select></label>
        <fieldset className="professional-days"><legend>Días de atención para los próximos 30 días</legend>
          {DIAS_SEMANA.map(([dia, etiqueta]) => <label key={dia}><input type="checkbox" checked={diasAtencion.includes(dia)} onChange={() => setDiasAtencion((actual) => actual.includes(dia) ? actual.filter((item) => item !== dia) : [...actual, dia])} /> {etiqueta}</label>)}
        </fieldset>
        <label>Desde<input type="time" required value={horaInicio} onChange={(event) => setHoraInicio(event.target.value)} /></label>
        <label>Hasta<input type="time" required value={horaFin} onChange={(event) => setHoraFin(event.target.value)} /></label>
        <label>Duración de la cita<select value={duracionCita} onChange={(event) => setDuracionCita(event.target.value)}>{[15, 20, 30, 45, 60].map((minutos) => <option key={minutos} value={minutos}>{minutos} min</option>)}</select></label>
      </div>
      {error && <p className="form-error" role="alert">{error}</p>}
      {mensaje && <p className="success-message" role="status">{mensaje}</p>}
      {obsoleto && <p className="form-error" role="alert">El catálogo mostrado es una copia desactualizada. No se habilitarán cambios hasta recuperar el hospital.</p>}
      <div className="professional-actions"><button className="primary-button" type="submit" disabled={!hospital || cargando || guardando || obsoleto || !!error}>{guardando ? 'Guardando habilitación…' : 'Habilitar en el hospital'}</button>
        <button className="secondary-button" type="button" onClick={() => cargarCatalogo()} disabled={!hospital || cargando || guardando}>Actualizar catálogo</button></div>
      {!cargando && hospital && !error && medicosDisponibles.length === 0 && <p className="muted-copy">No hay cuentas médicas activas con CMP y especialidad completos.</p>}
    </form>

    <section className="table-card schedule-table-card">
      <div className="table-heading"><div><h2>Profesionales habilitados</h2><p>{hospital ? NOMBRES[hospital] : 'Selecciona un hospital para consultar sus asignaciones.'}</p></div></div>
      <div className="table-scroll"><table><thead><tr><th>PROFESIONAL</th><th>CMP</th><th>ESPECIALIDAD</th><th>SERVICIO</th><th>SEDE</th><th>CONSULTORIO</th></tr></thead>
        <tbody>{asignacionesActuales.map((item, indice) => <tr key={item.assignmentId || `${item.subject}-${item.serviceCode}-${indice}`}>
          <td>{item.name || 'Profesional registrado'}</td><td>{item.license || item.medicoESSAID?.license || '—'}</td><td>{item.specialty || item.medicoESSAID?.specialty || '—'}</td><td>{item.serviceCode}</td><td>{item.site}</td><td>{item.room}</td>
        </tr>)}
        {!cargando && hospital && !error && asignacionesActuales.length === 0 && <tr><td className="empty-row" colSpan="6">Todavía no hay profesionales asignados en este hospital.</td></tr>}
        {!hospital && <tr><td className="empty-row" colSpan="6">Selecciona un hospital.</td></tr>}
        {cargando && <tr><td className="empty-row" colSpan="6">Consultando el hospital…</td></tr>}
        {error && <tr><td className="empty-row" colSpan="6">No se pudo cargar la lista de asignaciones.</td></tr>}</tbody>
      </table></div>
    </section>
  </section>;
}
