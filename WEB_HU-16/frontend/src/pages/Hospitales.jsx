import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api'
import { Alerta, Cargando, Encabezado, Vacio } from '../components/ui'

/** Hospitales registrados y búsqueda por ubicación. */
export default function Hospitales() {
  const [hospitales, setHospitales] = useState(null)
  const [distritos, setDistritos] = useState([])
  const [filtro, setFiltro] = useState({ distrito: '', ciudad: '', texto: '' })
  const [error, setError] = useState('')

  const cargar = async (f = filtro) => {
    setError('')
    try {
      const params = new URLSearchParams(Object.entries(f).filter(([, v]) => v.trim() !== ''))
      setHospitales(await api.get(`/api/hospitales${params.toString() ? `?${params}` : ''}`))
    } catch (e) {
      setError(e.message)
    }
  }

  useEffect(() => {
    cargar()
    api.get('/api/hospitales/distritos').then(setDistritos).catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const cambiar = (e) => setFiltro({ ...filtro, [e.target.name]: e.target.value })
  const buscar = (e) => { e.preventDefault(); cargar() }
  const limpiar = () => {
    const vacio = { distrito: '', ciudad: '', texto: '' }
    setFiltro(vacio)
    cargar(vacio)
  }

  return (
    <>
      <Encabezado titulo="Hospitales"
                  subtitulo="Consulta los establecimientos registrados en EssAid y fíltralos por ubicación." />

      <form className="tarjeta" onSubmit={buscar}>
        <div className="fila" style={{ gridTemplateColumns: '1fr 1fr 1.4fr auto auto', alignItems: 'end' }}>
          <label className="campo">
            <span>Distrito</span>
            <select name="distrito" value={filtro.distrito} onChange={cambiar}>
              <option value="">Todos</option>
              {distritos.map((d) => <option key={d}>{d}</option>)}
            </select>
          </label>
          <label className="campo">
            <span>Ciudad</span>
            <input name="ciudad" value={filtro.ciudad} onChange={cambiar} placeholder="Ej: Lima" />
          </label>
          <label className="campo">
            <span>Nombre o dirección</span>
            <input name="texto" value={filtro.texto} onChange={cambiar} placeholder="Ej: Central" />
          </label>
          <button type="submit">Buscar</button>
          <button type="button" className="btn-sec" onClick={limpiar}>Limpiar</button>
        </div>
      </form>

      <div style={{ marginTop: 16 }}>
        <Alerta>{error}</Alerta>
        {!hospitales ? <Cargando /> : hospitales.length === 0 ? (
          <Vacio>No se encontraron hospitales con esos filtros.</Vacio>
        ) : (
          <>
            <p className="sub" style={{ color: 'var(--texto-suave)' }}>{hospitales.length} resultado(s)</p>
            <div className="grilla">
              {hospitales.map((h) => (
                <article key={h.id} className="item">
                  <h3>{h.nombre}</h3>
                  <p>{h.direccion}</p>
                  <p>{h.distrito}, {h.ciudad}</p>
                  {h.telefono && <p>Tel. {h.telefono}</p>}
                  <div className="item-pie">
                    <span className="estado estado-info">{h.totalServicios} servicio(s)</span>
                    <Link className="btn btn-chico" to={`/hospitales/${h.id}`} state={{ hospital: h }}>Ver servicios</Link>
                  </div>
                </article>
              ))}
            </div>
          </>
        )}
      </div>
    </>
  )
}
