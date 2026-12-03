import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { api, borrarToken, configurarSesionExpirada, guardarToken, leerToken, restaurarSesion } from '../api'

const CLAVE_USUARIO = 'essaid_usuario'
const AuthContext = createContext(null)

function leerUsuarioGuardado() {
  try {
    const texto = localStorage.getItem(CLAVE_USUARIO)
    return texto && leerToken() ? JSON.parse(texto) : null
  } catch {
    return null
  }
}

export function AuthProvider({ children }) {
  const [usuario, setUsuario] = useState(leerUsuarioGuardado)

  const cerrarSesion = useCallback(() => {
    borrarToken()
    try { localStorage.removeItem(CLAVE_USUARIO) } catch { /* sin almacenamiento */ }
    setUsuario(null)
  }, [])

  useEffect(() => {
    configurarSesionExpirada(cerrarSesion)
  }, [cerrarSesion])

  useEffect(() => {
    if (!usuario) return undefined
    let vigente = true
    restaurarSesion().then(ok => { if (vigente && !ok) cerrarSesion() })
    return () => { vigente = false }
  }, [cerrarSesion, usuario])

  // Guarda el token y los datos de identidad recibidos al iniciar sesión.
  const iniciarSesion = useCallback(async (correo, password) => {
    const respuesta = await api.post('/api/auth/login', { correo, password })
    guardarToken(respuesta.token, respuesta.refresh)
    try { localStorage.setItem(CLAVE_USUARIO, JSON.stringify(respuesta.usuario)) } catch { /* sin almacenamiento */ }
    setUsuario(respuesta.usuario)
    return respuesta.usuario
  }, [])

  const actualizarUsuario = useCallback((datos) => {
    setUsuario(datos)
    try { localStorage.setItem(CLAVE_USUARIO, JSON.stringify(datos)) } catch { /* sin almacenamiento */ }
  }, [])

  const valor = useMemo(
    () => ({ usuario, iniciarSesion, cerrarSesion, actualizarUsuario }),
    [usuario, iniciarSesion, cerrarSesion, actualizarUsuario],
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}

export function useAuth() {
  return useContext(AuthContext)
}
