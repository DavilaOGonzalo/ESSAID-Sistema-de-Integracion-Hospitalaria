import React, { useState } from 'react';

const estados = ['RESERVADA_TEMPORALMENTE', 'CONFIRMADA', 'EN_ATENCION', 'CANCELADA', 'COMPLETADA', 'AUSENTE', 'ANULADA'];
const hospitalesFormales = [
  ['HOSPITAL-1', 'Hospital Nacional Arzobispo Loayza'],
  ['HOSPITAL-2', 'Hospital Nacional Cayetano Heredia'],
  ['HOSPITAL-3', 'Hospital Nacional Dos de Mayo'],
];
const nombreHospital = (codigo) => hospitalesFormales.find(([id]) => id === codigo)?.[1] || codigo;

function referenciaPaciente(value) {
  const reference = String(value || '');
  const separator = reference.indexOf(':');
  if (separator < 0) return reference || '—';
  const hospitalCode = reference.slice(0, separator);
  const patientId = reference.slice(separator + 1);
  return `${nombreHospital(hospitalCode)} · ${patientId}`;
}

function fechaCorta(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('es-PE', { dateStyle: 'medium', timeStyle: 'short' });
}

function etiquetaEstado(value) {
  return ({
    RESERVADA_TEMPORALMENTE: 'Reserva temporal', CONFIRMADA: 'Confirmada', CANCELADA: 'Cancelada',
    EN_ATENCION: 'En atención', COMPLETADA: 'Completada', AUSENTE: 'Ausente', ANULADA: 'Anulada',
  })[value] || value;
}

export default function CitasOperativasPage({ citas, totalCitas, hospitales, cargando, error, mensaje, onBuscar }) {
  const [filtros, setFiltros] = useState({ hospital: '', status: '' });
  const actualizar = (event) => {
    const siguientes = { ...filtros, [event.target.name]: event.target.value };
    setFiltros(siguientes);
    onBuscar(siguientes);
  };

  return (
    <section className="admin-content">
      <div className="page-heading">
        <div><p className="eyebrow">SUPERVISIÓN OPERATIVA</p><h1>Citas hospitalarias</h1>
          <p className="heading-copy">Consulta una copia de sincronización de las citas. Cada hospital conserva y actualiza su propia agenda.</p></div>
        <span className="appointment-status appointment-status-confirmada">Solo lectura</span>
      </div>

      <div className="appointment-filter-card">
        <div className="appointment-filter-heading"><div><h2>Filtrar citas</h2><p>Datos operativos sincronizados, sin información clínica.</p></div></div>
        <div className="appointment-filter-fields appointment-filter-fields-simple">
          <label>Hospital<select name="hospital" value={filtros.hospital} onChange={actualizar}><option value="">Todos</option>{hospitalesFormales.map(([code, nombre]) => <option key={code} value={code}>{nombre}</option>)}</select></label>
          <label>Estado<select name="status" value={filtros.status} onChange={actualizar}><option value="">Todos</option>{estados.map((status) => <option key={status} value={status}>{etiquetaEstado(status)}</option>)}</select></label>
        </div>
      </div>

      {error && <p className="form-error" role="alert">No se pudieron consultar las citas: {error}</p>}
      {mensaje && <p role="status">{mensaje}</p>}
      <section className="table-card appointment-table-card">
        <div className="table-heading"><div><h2>Citas sincronizadas</h2><p>{totalCitas} resultados en la consulta</p></div></div>
        <div className="table-scroll"><table><thead><tr><th>Hospital</th><th>Paciente (ref.)</th><th>Médico</th><th>Especialidad</th><th>Fecha y hora</th><th>Estado</th><th>Detalle</th></tr></thead>
          <tbody>{citas.map((cita) => <tr key={cita.id}>
            <td>{nombreHospital(cita.sourceHospital)}</td><td title={referenciaPaciente(cita.patientReference)}>{referenciaPaciente(cita.patientReference)}</td><td>{cita.doctorName || 'No disponible'}</td><td>{cita.specialty || 'No disponible'}</td>
            <td>{fechaCorta(cita.start)}</td><td><span className="appointment-status">{etiquetaEstado(cita.status)}</span></td>
            <td><details className="appointment-detail"><summary>Ver</summary><dl>
              <dt>Referencia</dt><dd>{cita.sourceRecordId}</dd>
              <dt>Servicio</dt><dd>{cita.serviceCode || '—'}</dd>
              <dt>Finaliza</dt><dd>{fechaCorta(cita.end)}</dd>
              <dt>Pago</dt><dd>{cita.paymentMode ? `${cita.paymentMode}${cita.price == null ? '' : ` · ${cita.currency} ${cita.price}`}` : '—'}</dd>
              <dt>Sincronizada</dt><dd>{fechaCorta(cita.lastSyncedAt)}</dd>
            </dl></details></td>
          </tr>)}{citas.length === 0 && <tr><td className="empty-row" colSpan="7">{cargando ? 'Cargando…' : error ? 'No se pudieron cargar resultados.' : filtros.hospital && hospitales.find((item) => item.sourceHospital === filtros.hospital)?.status === 'NO_SYNC' ? 'Este hospital aún no tiene citas sincronizadas.' : 'No hay citas para esta selección.'}</td></tr>}</tbody>
        </table></div>
        <p className="muted-copy">No se muestran diagnósticos, antecedentes, justificaciones ni detalles del expediente. Esta vista no permite cambiar citas ni horarios.</p>
      </section>
    </section>
  );
}
