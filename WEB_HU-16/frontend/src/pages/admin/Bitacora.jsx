import { useEffect, useState } from 'react'
import { api } from '../../api'
import { NOMBRE_ROL } from '../../auth/roles'
import { Alerta, Cargando, Encabezado, Vacio, fechaHora } from '../../components/ui'

const ENTIDADES = ['', 'Usuario', 'Atencion', 'Servicio', 'Cita']
const COLOR = { REGISTRAR: 'estado-ok', MODIFICAR: 'estado-info', ELIMINAR: 'estado-mal', CANCELAR: 'estado-mal' }
const ACCIONES = {
  SINCRONIZAR_EXPEDIENTE: 'Sincronizar expediente',
  CONSULTAR_EXPEDIENTE: 'Consultar expediente',
  CONSULTAR_RECURSO: 'Consultar información clínica',
  CONSULTAR_CITAS: 'Consultar citas',
  ACTIVIDAD: 'Actividad en EssAid',
}

/**
 * Bitacora de auditoria (P2). Los registros los genera automaticamente el aspecto AOP.
 * - modo "todos": GET /api/auditoria (solo ADMINISTRADOR)
 * - modo "mia":   GET /api/auditoria/mia (cualquier usuario)
 */
export default function Bitacora({ modo = 'todos' }) {
  const [registros, setRegistros] = useState(null)
  const [entidad, setEntidad] = useState('')
  const [error, setError] = useState('')
  const esAdmin = modo === 'todos'

  useEffect(() => {
    setRegistros(null)
    const ruta = esAdmin ? `/api/auditoria${entidad ? `?entidad=${entidad}` : ''}` : '/api/auditoria/mia'
    api.get(ruta).then(setRegistros).catch((e) => setError(e.message))
  }, [entidad, esAdmin])

  return (
    <>
      <Encabezado hu="Auditoría" titulo={esAdmin ? 'Bitácora de auditoría' : 'Mi actividad'}
                  subtitulo={esAdmin
                    ? 'Operaciones registradas automáticamente sobre las entidades del sistema.'
                    : 'Operaciones que realizaste en EssAid.'}>
        {esAdmin && (
          <select value={entidad} onChange={(e) => setEntidad(e.target.value)}>
            {ENTIDADES.map((x) => <option key={x} value={x}>{x || 'Todas las entidades'}</option>)}
          </select>
        )}
      </Encabezado>

      <Alerta>{error}</Alerta>
      {!registros ? (error ? null : <Cargando />) : registros.length === 0 ? <Vacio>Sin registros.</Vacio> : (
        <div className="tarjeta tabla-scroll">
          <table>
            <thead>
              {esAdmin
                ? <tr><th>#</th><th>Fecha y hora</th><th>Usuario</th><th>Rol</th><th>Operación</th><th>Entidad</th><th>ID registro</th><th>Detalle</th></tr>
                : <tr><th>Fecha y hora</th><th>Actividad</th><th>Hospital</th><th>Resultado</th></tr>}
            </thead>
            <tbody>
              {registros.map((r) => (
                <tr key={r.id}>
                  {esAdmin ? <>
                    <td>{r.id}</td>
                    <td>{fechaHora(r.fechaHora)}</td>
                    <td>{r.usuario}</td>
                    <td>{NOMBRE_ROL[r.rol] || r.rol || '—'}</td>
                    <td><span className={`estado ${COLOR[r.operacion] || ''}`}>{r.operacion}</span></td>
                    <td>{r.entidad}</td>
                    <td>{r.entidadId ?? '—'}</td>
                    <td>{r.detalle}</td>
                  </> : <>
                    <td>{fechaHora(r.fechaHora)}</td>
                    <td>{ACCIONES[r.operacion] || r.operacion}</td>
                    <td>{r.hospital || 'EssAid'}</td>
                    <td>{r.detalle}</td>
                  </>}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
