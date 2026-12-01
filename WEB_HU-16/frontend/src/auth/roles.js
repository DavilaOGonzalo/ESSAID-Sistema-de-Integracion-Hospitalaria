// Opciones del menu segun el rol (P5: mostrar unicamente las opciones permitidas).
// El backend vuelve a validar cada permiso; esto solo controla lo que se ve.

export const ROLES = {
  PACIENTE: 'PACIENTE',
  MEDICO: 'MEDICO',
  PERSONAL_SALUD: 'PERSONAL_SALUD',
  RECEPCIONISTA: 'RECEPCIONISTA',
  ADMINISTRADOR: 'ADMINISTRADOR',
}

export const NOMBRE_ROL = {
  PACIENTE: 'Paciente',
  MEDICO: 'Médico',
  PERSONAL_SALUD: 'Personal de salud',
  RECEPCIONISTA: 'Recepcionista',
  ADMINISTRADOR: 'Administrador',
}

const TODOS = Object.values(ROLES)

export const MENU = [
  { ruta: '/medico/pacientes', texto: 'Buscar paciente', roles: [ROLES.MEDICO] },
  { ruta: '/hospitales', texto: 'Hospitales', roles: TODOS },
  { ruta: '/mis-citas', texto: 'Mis citas', roles: [ROLES.PACIENTE] },
  { ruta: '/expedientes', texto: 'Expedientes', roles: [ROLES.PACIENTE] },
  { ruta: '/personal/disponibilidad', texto: 'Disponibilidad', roles: [ROLES.PERSONAL_SALUD, ROLES.ADMINISTRADOR] },
  { ruta: '/admin/bitacora', texto: 'Bitácora de auditoría', roles: [ROLES.ADMINISTRADOR] },
  { ruta: '/perfil', texto: 'Mis datos', roles: TODOS },
  { ruta: '/mi-actividad', texto: 'Mi actividad', roles: TODOS },
]

// P5: a donde redirigir despues del inicio de sesion
export const INICIO_POR_ROL = {
  PACIENTE: '/perfil',
  MEDICO: '/medico/pacientes',
  PERSONAL_SALUD: '/personal/disponibilidad',
  ADMINISTRADOR: '/admin/bitacora',
  RECEPCIONISTA: '/hospitales',
}

export function menuDe(rol) {
  return MENU.filter((item) => item.roles.includes(rol))
}
