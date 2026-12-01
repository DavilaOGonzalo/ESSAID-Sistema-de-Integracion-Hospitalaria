import { Navigate, Route, Routes } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { INICIO_POR_ROL, ROLES } from './auth/roles'
import RutaProtegida from './auth/RutaProtegida'
import Layout from './components/Layout'
import NoAutorizado from './pages/NoAutorizado'
import Login from './pages/Login'
import Registro from './pages/Registro'
import MiPerfil from './pages/paciente/MiPerfil'
import BuscarPaciente from './pages/medico/BuscarPaciente'
import PacienteDetalle from './pages/medico/PacienteDetalle'
import Hospitales from './pages/Hospitales'
import HospitalDetalle from './pages/HospitalDetalle'
import Disponibilidad from './pages/personal/Disponibilidad'
import ReservarCita from './pages/paciente/ReservarCita'
import MisCitas from './pages/paciente/MisCitas'
import Expedientes from './pages/paciente/Expedientes'
import Bitacora from './pages/admin/Bitacora'

const { PACIENTE, MEDICO, PERSONAL_SALUD, ADMINISTRADOR } = ROLES

function Inicio() {
  const { usuario } = useAuth()
  return <Navigate to={usuario ? INICIO_POR_ROL[usuario.rol] : '/login'} replace />
}

export default function App() {
  return (
    <Routes>
      {/* RUTAS PUBLICAS */}
      <Route path="/login" element={<Login />} />
      <Route path="/registro" element={<Registro />} />

      {/* RUTAS PRIVADAS (con menu lateral) */}
      <Route element={<RutaProtegida><Layout /></RutaProtegida>}>
        {/* EP-01 */}
        <Route path="/perfil" element={<MiPerfil />} />

        {/* EP-02: solo MEDICO */}
        <Route path="/medico/pacientes" element={<RutaProtegida roles={[MEDICO]}><BuscarPaciente /></RutaProtegida>} />
        <Route path="/medico/pacientes/:id" element={<RutaProtegida roles={[MEDICO]}><PacienteDetalle /></RutaProtegida>} />

        {/* EP-03 */}
        <Route path="/hospitales" element={<Hospitales />} />
        <Route path="/hospitales/:id" element={<HospitalDetalle />} />
        <Route path="/personal/disponibilidad"
               element={<RutaProtegida roles={[PERSONAL_SALUD, ADMINISTRADOR]}><Disponibilidad /></RutaProtegida>} />

        {/* EP-04: solo PACIENTE */}
        <Route path="/servicios/:id/horarios" element={<RutaProtegida roles={[PACIENTE]}><ReservarCita /></RutaProtegida>} />
        <Route path="/mis-citas" element={<RutaProtegida roles={[PACIENTE]}><MisCitas /></RutaProtegida>} />
        <Route path="/expedientes" element={<RutaProtegida roles={[PACIENTE]}><Expedientes /></RutaProtegida>} />

        {/* AUDITORIA */}
        <Route path="/mi-actividad" element={<Bitacora modo="mia" />} />
        <Route path="/admin/bitacora" element={<RutaProtegida roles={[ADMINISTRADOR]}><Bitacora /></RutaProtegida>} />
      </Route>

      <Route path="/no-autorizado" element={<NoAutorizado />} />
      <Route path="*" element={<Inicio />} />
    </Routes>
  )
}
