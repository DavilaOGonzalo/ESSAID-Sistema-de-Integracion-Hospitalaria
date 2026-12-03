// Contrato Web sobre la identidad y las agendas oficiales de ESSAID.
const BASE = import.meta.env.VITE_API_URL || ''
const KEY = 'essaid_token'
const REFRESH = 'essaid_refresh'
export const HOSPITAL_NAMES = Object.freeze({
  'HOSPITAL-1': 'Hospital Nacional Arzobispo Loayza',
  'HOSPITAL-2': 'Hospital Nacional Cayetano Heredia',
  'HOSPITAL-3': 'Hospital Nacional Dos de Mayo',
})
export class ApiError extends Error { constructor(estado, mensaje, campos = {}) { super(mensaje); this.estado = estado; this.campos = campos } }
let expired = () => {}
let refreshInFlight = null
export const configurarSesionExpirada = fn => { expired = fn }
export const guardarToken = (token, refresh) => {
  localStorage.setItem(KEY, token)
  if (refresh) localStorage.setItem(REFRESH, refresh)
  else localStorage.removeItem(REFRESH)
}
export const leerToken = () => localStorage.getItem(KEY)
export const borrarToken = () => { localStorage.removeItem(KEY); localStorage.removeItem(REFRESH) }

export async function restaurarSesion() {
  const token = leerToken()
  if (!token) return false
  try {
    const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
    if (!Number.isFinite(payload.exp)) return false
    if (payload.exp > Date.now() / 1000 + 30) return true
    if (!localStorage.getItem(REFRESH)) return false
    const controller = new AbortController()
    const timeout = setTimeout(() => controller.abort(), 12000)
    try { return await renovarSesion(controller.signal) }
    finally { clearTimeout(timeout) }
  } catch {
    // Keep the current UI during transient network failures; protected requests
    // will retry refresh and report an expired session if the token is rejected.
    return Boolean(localStorage.getItem(REFRESH))
  }
}

function puedeRenovar(path) {
  // Login, registration, and the refresh endpoint are public/token-issuing
  // requests. Protected identity endpoints still need the normal refresh flow.
  return !['/api/auth/token/', '/api/auth/token/refresh/', '/api/auth/register/'].includes(path)
}

async function renovarSesion(signal) {
  if (!refreshInFlight) {
    refreshInFlight = (async () => {
      const rotate = async () => {
        // Read after acquiring the cross-tab lock, since another tab may have
        // already rotated the refresh token while this request was waiting.
        const refresh = localStorage.getItem(REFRESH)
        if (!refresh) return false
        const rotated = await fetch(BASE + '/api/auth/token/refresh/', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refresh }),
          signal,
        })
        if (!rotated.ok) return false
        const fresh = await rotated.json()
        if (!fresh.access) return false
        guardarToken(fresh.access, fresh.refresh || refresh)
        return true
      }
      const locks = globalThis.navigator?.locks
      return locks ? locks.request('essaid-token-refresh', rotate) : rotate()
    })().finally(() => { refreshInFlight = null })
  }
  return refreshInFlight
}

async function http(method, path, body, timeoutMs = 12000) {
  const controller = new AbortController(), timer = setTimeout(() => controller.abort(), timeoutMs)
  let response
  const send = () => fetch(BASE + path, { method, headers: { 'Content-Type': 'application/json', ...(leerToken() ? { Authorization: `Bearer ${leerToken()}` } : {}) }, body: body === undefined ? undefined : JSON.stringify(body), signal: controller.signal })
  try {
    try {
      response = await send()
    } catch {
      throw new ApiError(0, 'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.')
    }

    if (response.status === 401 && leerToken() && puedeRenovar(path)) {
      let renewed = false
      if (localStorage.getItem(REFRESH)) {
        try { renewed = await renovarSesion(controller.signal) } catch { renewed = false }
      }
      if (renewed) {
        try { response = await send() }
        catch { throw new ApiError(0, 'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.') }
      }
      if (response.status === 401) {
        expired()
        throw new ApiError(401, 'Tu sesión venció. Inicia sesión de nuevo.')
      }
    }
  } finally { clearTimeout(timer) }
  let data
  try { const text = await response.text(); data = text ? JSON.parse(text) : null }
  catch { throw new ApiError(502, 'La API devolvió una respuesta inválida.') }
  if (!response.ok) {
    if (response.status === 401 && leerToken()) expired()
    const detail = data?.detail || data?.message || data?.errorCode
    const fallback = response.status === 403
      ? 'Tu cuenta no tiene permiso para realizar esta consulta.'
      : response.status >= 500
        ? 'El servicio no respondió correctamente. Inténtalo de nuevo.'
        : `La operación fue rechazada (HTTP ${response.status}).`
    throw new ApiError(response.status, typeof detail === 'string' ? detail : fallback, data || {})
  }
  return data
}
const service = (hospital, s) => ({ id: `${hospital}:${s.code}`, hospitalId: hospital, nombre: s.name, descripcion: s.description || '', especialidad: s.specialty || '', medicos: (s.doctors || []).map(d => d.name), doctorOptions: s.doctors || [], disponible: !!s.active, modalidadPago: s.paymentMode, requiereAutorizacion: !!s.authorizationRequired })
const appointment = (hospital, c) => ({ id: `${hospital}:${c.id}`, hospital: HOSPITAL_NAMES[hospital], servicio: c.serviceName || c.serviceCode, medico: c.doctorName || c.doctorSubject || '', fecha: c.start?.slice(0, 10), horaInicio: c.start?.slice(11, 16), horaFin: c.end?.slice(11, 16), estado: c.status })

async function request(method, path, body) {
  if (path === '/api/auth/login' && method === 'POST') {
    const r = await http('POST', '/api/auth/token/', { email: body.correo, password: body.password })
    return { token: r.access, refresh: r.refresh, usuario: { id: r.user.id, nombres: r.user.nombre, apellidos: r.user.apellido, correo: body.correo, rol: r.user.rol.toUpperCase() } }
  }
  if (path === '/api/auth/registro' && method === 'POST') return http('POST', '/api/auth/register/', {
    nombre: body.nombres, apellido: body.apellidos, email: body.correo, password1: body.password, password2: body.confirmar,
    tipo_documento: 'DNI', numero_documento: body.dni, caracter_verificador: body.verificador,
    fecha_nacimiento: body.fechaNacimiento, celular: body.telefono, terminos_aceptados: body.terminos, tratamiento_datos_autorizado: body.datos,
  })
  if (path === '/api/hospitales/distritos') return []
  const catalog = path.match(/^\/api\/hospitales\/(HOSPITAL-[123])\/servicios$/)
  if (catalog && method === 'GET') { const r = await http('GET', `/api/paciente/hospitales/${catalog[1]}/servicios/`); return r.services.map(s => service(catalog[1], s)) }
  if (path.startsWith('/api/hospitales') && method === 'GET') {
    const r = await http('GET', '/api/paciente/hospitales/'), q = new URLSearchParams(path.split('?')[1] || '')
    return r.hospitals.map(h => ({ id: h.id, nombre: h.name, direccion: '', distrito: '', ciudad: '', totalServicios: h.servicesCount, disponible: h.status === 'AVAILABLE' }))
      .filter(h => !q.get('texto') || h.nombre.toLowerCase().includes(q.get('texto').toLowerCase()))
  }
  if (path.startsWith('/api/horarios?') && method === 'GET') {
    const [hospital, code] = (new URLSearchParams(path.split('?')[1]).get('servicioId') || '').split(':')
    if (!HOSPITAL_NAMES[hospital] || !code) throw new ApiError(400, 'Servicio inválido.')
    const date = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    const r = await http('GET', `/api/paciente/hospitales/${hospital}/servicios/${encodeURIComponent(code)}/disponibilidad/?desde=${date(new Date())}&hasta=${date(new Date(Date.now() + 90 * 86400000))}`)
    return r.slots.map(s => ({ id: `${hospital}:${s.id}`, fecha: s.start.slice(0, 10), horaInicio: s.start.slice(11, 16), horaFin: s.end?.slice(11, 16) || '', medico: s.doctorName || s.doctorSubject, doctorSubject: s.doctorSubject, servicio: s.serviceName || code, hospital: HOSPITAL_NAMES[hospital], serviceCode: code, startAt: s.start }))
  }
  if (path === '/api/citas' && method === 'POST') {
    const [hospital, slot] = String(body.horarioId).split(/:(.+)/), scheduleId = Number(slot?.split(':')[0])
    if (!HOSPITAL_NAMES[hospital] || !scheduleId) throw new ApiError(400, 'Selecciona un horario válido.')
    const r = await http('POST', `/api/paciente/hospitales/${hospital}/citas/reservas/`, { scheduleId, serviceCode: body.serviceCode, startAt: body.startAt, operationRef: body.operationRef || crypto.randomUUID() })
    if (r.appointment?.paymentMode === 'UPFRONT') {
      try { await http('POST', `/api/paciente/hospitales/${hospital}/citas/${r.appointment.id}/pagos/simular/`, { operationRef: `payment-${hospital}-${r.appointment.id}` }) }
      catch (error) { return { ...r, paymentError: error.message } }
    }
    return r
  }
  if (path.startsWith('/api/citas') && method === 'GET') {
    const r = await http('GET', '/api/paciente/citas/')
    if (r.status === 'UNAVAILABLE') throw new ApiError(503, 'Los hospitales no respondieron; vuelve a actualizar.')
    const active = new URLSearchParams(path.split('?')[1]).get('vigentes') !== 'false'
    const appointments = r.hospitals.flatMap(h => h.appointments.map(c => appointment(h.sourceHospital, c))).filter(c => !active || ['RESERVADA_TEMPORALMENTE', 'CONFIRMADA', 'EN_ATENCION'].includes(c.estado))
    appointments.warning = r.status === 'PARTIAL' ? 'Algunos hospitales no respondieron. Se muestran las citas disponibles.' : ''
    return appointments
  }
  const cancel = path.match(/^\/api\/citas\/(HOSPITAL-[123]):(\d+)\/cancelar$/)
  if (cancel && method === 'PATCH') return http('POST', `/api/paciente/hospitales/${cancel[1]}/citas/${cancel[2]}/cancelar/`, {})
  if (path === '/api/perfil' && method === 'GET') {
    const identity = await http('GET', '/api/auth/identity/')
    if (identity.rol === 'medico') {
      const r = await http('GET', '/api/doctor/profile/')
      return { datosPersonales: { id: identity.id, nombres: r.personal.nombre, apellidos: r.personal.apellido,
        correo: r.personal.email, telefono: r.personal.celular, rol: 'MEDICO', especialidad: r.professional.especialidad,
        direccion: r.professional.direccion, fechaNacimiento: r.professional.fecha_nacimiento,
        genero: r.professional.genero, cmp: r.professional.cmp,
        identificacionComplementaria: r.professional.identificacion_complementaria }, datosMedicos: {} }
    }
    if (identity.rol !== 'paciente') return { datosPersonales: { id: identity.id, nombres: identity.nombre, apellidos: identity.apellido, correo: identity.email, rol: identity.rol.toUpperCase() }, datosMedicos: {} }
    const r = await http('GET', '/api/patient/profile/')
    return { datosPersonales: { id: r.personal.id, nombres: r.personal.nombre, apellidos: r.personal.apellido, dni: r.personal.numero_documento, correo: r.personal.email, telefono: r.personal.celular, fechaNacimiento: r.personal.fecha_nacimiento, rol: 'PACIENTE' }, datosMedicos: { grupoSanguineo: r.medical.tipo_sangre, alergias: r.medical.alergias, medicamentosActuales: r.medical.medicamentos_actuales } }
  }
  if (path === '/api/perfil' && method === 'PUT') {
    const identity = await http('GET', '/api/auth/identity/')
    if (identity.rol === 'medico') {
      await http('PUT', '/api/doctor/profile/', Object.fromEntries(Object.entries({
        nombre: body.nombres, apellido: body.apellidos, email: body.correo, celular: body.telefono,
        especialidad: body.especialidad, direccion: body.direccion, fecha_nacimiento: body.fechaNacimiento,
        genero: body.genero, identificacion_complementaria: body.identificacionComplementaria,
        password: body.password || undefined,
      }).filter(([, value]) => value !== undefined && value !== '')))
      return request('GET', '/api/perfil')
    }
    await http('PUT', '/api/patient/profile/', Object.fromEntries(Object.entries({
      nombre: body.nombres, apellido: body.apellidos, email: body.correo, celular: body.telefono,
      contacto_emergencia_nombre: body.contactoEmergenciaNombre || '',
      contacto_emergencia_telefono: body.contactoEmergenciaTelefono || '', fecha_nacimiento: body.fechaNacimiento,
      direccion: body.direccion, password: body.password || undefined,
    }).filter(([, value]) => value !== undefined && value !== '')))
    return request('GET', '/api/perfil')
  }
  if (path === '/api/expedientes' && method === 'GET') return http('GET', '/api/paciente/expediente-hospitales/', undefined, 90000)
  // Keep the legacy web contract and the backend endpoint aliases on the same
  // authenticated implementation. Older cached clients may send either path
  // with or without a trailing slash.
  if (method === 'GET' && ['/api/auditoria/mia', '/api/auditoria/mia/', '/api/actividad/mia', '/api/actividad/mia/'].includes(path)) {
    return http('GET', '/api/actividad/mia/')
  }
  const search = path.match(/^\/api\/pacientes\/dni\/(\d{8})$/)
  if (search && method === 'GET') {
    const r = await http('GET', `/api/medico/pacientes/?q=${search[1]}`)
    const p = r.results?.find(x => x.dni === search[1])
    if (!p) throw new ApiError(404, 'No existe una relación asistencial autorizada con este paciente.')
    return { id: p.id, nombres: p.nombre, apellidos: p.apellido, dni: p.dni, fechaNacimiento: p.fecha_nacimiento, telefono: '', correo: '' }
  }
  const doctorRecord = path.match(/^\/api\/pacientes\/(\d+)\/expediente-hospitales$/)
  if (doctorRecord && method === 'GET') return http('GET', `/api/medico/pacientes/${doctorRecord[1]}/expediente-hospitales/`)
  const patientAntecedentes = path.match(/^\/api\/pacientes\/(\d+)\/antecedentes$/)
  if (patientAntecedentes && method === 'GET') return http('GET', `/api/medico/pacientes/${patientAntecedentes[1]}/antecedentes/`)
  const patientAttentions = path.match(/^\/api\/pacientes\/(\d+)\/atenciones$/)
  if (patientAttentions && method === 'GET') {
    const result = await http('GET', `/api/medico/pacientes/${patientAttentions[1]}/atenciones/`)
    return result.results || result
  }
  throw new ApiError(501, 'Esta función aún no tiene un contrato REST seguro en ESSAID integrado.')
}
export const api = { get: path => request('GET', path), post: (path, body) => request('POST', path, body), put: (path, body) => request('PUT', path, body), patch: (path, body) => request('PATCH', path, body) }
