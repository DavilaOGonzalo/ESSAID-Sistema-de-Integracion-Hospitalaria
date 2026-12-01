import { useEffect, useState } from 'react'
import { api } from '../../api'
import { useAuth } from '../../auth/AuthContext'
import { NOMBRE_ROL, ROLES } from '../../auth/roles'
import { Alerta, Campo, Cargando, Encabezado, fecha, fechaHora } from '../../components/ui'

const valor = (v) => v || '—'

/** Consulta y actualización de los datos de cuenta y perfil propio. */
export default function MiPerfil() {
  const { actualizarUsuario } = useAuth()
  const [perfil, setPerfil] = useState(null)
  const [editando, setEditando] = useState(false)
  const [form, setForm] = useState({})
  const [errores, setErrores] = useState({})
  const [error, setError] = useState('')
  const [exito, setExito] = useState('')
  const [guardando, setGuardando] = useState(false)

  useEffect(() => {
    api.get('/api/perfil').then(setPerfil).catch((e) => setError(e.message))
  }, [])

  const editar = () => {
    const p = perfil.datosPersonales
    setForm({ nombres: p.nombres || '', apellidos: p.apellidos || '', correo: p.correo || '', telefono: p.telefono || '',
      fechaNacimiento: p.fechaNacimiento || '', direccion: p.direccion || '', contactoEmergenciaNombre: '', contactoEmergenciaTelefono: '', password: '' })
    if (p.rol === ROLES.MEDICO) setForm((current) => ({ ...current, especialidad: p.especialidad || '', genero: p.genero || '', identificacionComplementaria: p.identificacionComplementaria || '' }))
    setErrores({})
    setExito('')
    setEditando(true)
  }

  const cambiar = (e) => setForm({ ...form, [e.target.name]: e.target.value })

  const guardar = async (e) => {
    e.preventDefault()
    setGuardando(true)
    setError('')
    setErrores({})
    try {
      const actualizado = await api.put('/api/perfil', form)
      setPerfil(actualizado)
      actualizarUsuario({ ...actualizado.datosPersonales, rol: actualizado.datosPersonales.rol })
      setEditando(false)
      setExito('Tus datos se actualizaron correctamente.')
    } catch (err) {
      setError(err.message)
      setErrores(err.campos)
    } finally {
      setGuardando(false)
    }
  }

  if (!perfil) return error ? <Alerta>{error}</Alerta> : <Cargando />

  const p = perfil.datosPersonales
  const m = perfil.datosMedicos || {}

  return (
    <>
      <Encabezado titulo="Mis datos"
                  subtitulo="Solo tú puedes ver esta información.">
        {!editando && [ROLES.PACIENTE, ROLES.MEDICO].includes(p.rol) && <button onClick={editar}>Editar mis datos</button>}
      </Encabezado>

      <Alerta tipo="ok">{exito}</Alerta>
      <Alerta>{error}</Alerta>

      {!editando ? (
        <div className="dos-columnas">
          <section className="tarjeta">
            <h2>Datos personales</h2>
            <dl className="datos">
              <dt>Nombres</dt><dd>{p.nombres} {p.apellidos}</dd>
              <dt>DNI</dt><dd>{p.dni}</dd>
              <dt>Correo</dt><dd>{p.correo}</dd>
              <dt>Teléfono</dt><dd>{valor(p.telefono)}</dd>
              <dt>Nacimiento</dt><dd>{fecha(p.fechaNacimiento)}</dd>
              <dt>Rol</dt><dd>{NOMBRE_ROL[p.rol]}</dd>
              {p.especialidad && <><dt>Especialidad</dt><dd>{p.especialidad}</dd></>}
              {p.cmp && <><dt>Registro profesional</dt><dd>{p.cmp}</dd></>}
            </dl>
          </section>

          <section className="tarjeta">
          <h2>Datos médicos · solo lectura</h2>
            <dl className="datos">
              <dt>Grupo sanguíneo</dt><dd>{valor(m.grupoSanguineo)}</dd>
              <dt>Alergias</dt><dd>{valor(m.alergias)}</dd>
              <dt>Cirugías</dt><dd>{valor(m.cirugias)}</dd>
              <dt>Hospitalizaciones</dt><dd>{valor(m.hospitalizaciones)}</dd>
              <dt>Medicamentos</dt><dd>{valor(m.medicamentosActuales)}</dd>
              <dt>Antec. familiares</dt><dd>{valor(m.antecedentesFamiliares)}</dd>
              <dt>Vacunas</dt><dd>{valor(m.vacunas)}</dd>
            </dl>
          </section>
        </div>
      ) : (
        <form className="tarjeta" onSubmit={guardar} noValidate>
          <h2>Cuenta y {p.rol === ROLES.MEDICO ? 'perfil profesional' : 'datos personales'}</h2>
          <div className="fila">
            <Campo etiqueta="Nombres" error={errores.nombre}>
              <input name="nombres" value={form.nombres} onChange={cambiar} required />
            </Campo>
            <Campo etiqueta="Apellidos" error={errores.apellido}>
              <input name="apellidos" value={form.apellidos} onChange={cambiar} required />
            </Campo>
          </div>
          <div className="fila">
            <Campo etiqueta="Correo" error={errores.email}>
              <input name="correo" type="email" value={form.correo} onChange={cambiar} required />
            </Campo>
            <Campo etiqueta="Teléfono" error={errores.celular}>
              <input name="telefono" value={form.telefono} onChange={cambiar} maxLength={9} />
            </Campo>
          </div>
          <div className="fila">
            <Campo etiqueta="Fecha de nacimiento">
              <input name="fechaNacimiento" type="date" value={form.fechaNacimiento} onChange={cambiar} />
            </Campo>
            <Campo etiqueta="Dirección">
              <input name="direccion" value={form.direccion} onChange={cambiar} />
            </Campo>
          </div>
          {p.rol === ROLES.MEDICO && <>
            <div className="fila">
              <Campo etiqueta="Especialidad">
                <input name="especialidad" value={form.especialidad} onChange={cambiar} required />
              </Campo>
              <Campo etiqueta="Género">
                <select name="genero" value={form.genero} onChange={cambiar}><option value="">Sin especificar</option><option value="femenino">Femenino</option><option value="masculino">Masculino</option><option value="otro">Otro</option><option value="no_especificado">No especificado</option></select>
              </Campo>
            </div>
            <Campo etiqueta="Identificación complementaria">
              <input name="identificacionComplementaria" value={form.identificacionComplementaria} onChange={cambiar} />
            </Campo>
          </>}
          <div className="fila">
            <Campo etiqueta="Contacto de emergencia">
              <input name="contactoEmergenciaNombre" value={form.contactoEmergenciaNombre} onChange={cambiar} />
            </Campo>
          </div>

          <Campo etiqueta="Teléfono del contacto de emergencia">
            <input name="contactoEmergenciaTelefono" value={form.contactoEmergenciaTelefono} onChange={cambiar} />
          </Campo>
          <Campo etiqueta="Nueva contraseña (opcional)" error={errores.password}>
            <input name="password" type="password" value={form.password} onChange={cambiar} autoComplete="new-password" />
          </Campo>

          <div className="acciones">
            <button type="submit" disabled={guardando}>{guardando ? 'Guardando...' : 'Guardar cambios'}</button>
            <button type="button" className="btn-sec" onClick={() => setEditando(false)}>Cancelar</button>
          </div>
        </form>
      )}
    </>
  )
}
