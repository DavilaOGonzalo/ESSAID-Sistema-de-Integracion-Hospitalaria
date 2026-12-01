// Componentes pequenos reutilizables

export function Encabezado({ titulo, subtitulo, hu, children }) {
  return (
    <header className="encabezado">
      <div>
        <h1>{titulo}</h1>
        {subtitulo && <p className="sub">{subtitulo}</p>}
      </div>
      {children && <div className="acciones">{children}</div>}
    </header>
  )
}

export function Alerta({ tipo = 'error', children }) {
  if (!children) return null
  return <div className={`alerta alerta-${tipo}`} role={tipo === 'error' ? 'alert' : 'status'}>{children}</div>
}

export function Cargando({ texto = 'Cargando...' }) {
  return <p className="cargando">{texto}</p>
}

export function Vacio({ children }) {
  return <p className="vacio">{children}</p>
}

export function Campo({ etiqueta, error, children }) {
  return (
    <label className={`campo ${error ? 'campo-error' : ''}`}>
      <span>{etiqueta}</span>
      {children}
      {error && <small>{error}</small>}
    </label>
  )
}

export function Estado({ valor }) {
  const clases = {
    PROGRAMADA: 'estado-ok',
    DISPONIBLE: 'estado-ok',
    CANCELADA: 'estado-mal',
    NO_DISPONIBLE: 'estado-mal',
    ATENDIDA: 'estado-info',
  }
  const textos = { NO_DISPONIBLE: 'NO DISPONIBLE' }
  return <span className={`estado ${clases[valor] || ''}`}>{textos[valor] || valor}</span>
}

// Formatos de fecha y hora
export const fecha = (iso) =>
  iso ? new Date(`${iso.length === 10 ? iso + 'T00:00:00' : iso}`).toLocaleDateString('es-PE', {
    weekday: 'short', day: '2-digit', month: 'short', year: 'numeric',
  }) : '—'

export const fechaHora = (iso) =>
  iso ? new Date(iso).toLocaleString('es-PE', {
    day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  }) : '—'

export const hora = (hhmmss) => (hhmmss ? hhmmss.slice(0, 5) : '—')
