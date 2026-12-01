import React from 'react';
import Hospitales from '../components/Hospitales.jsx';
import HospitalDetalle from '../components/HospitalDetalle.jsx';

export default function HospitalesPage({
  pagina, hospitales, navegar, mensajeHospital, cambiarEstadoHospital,
  procesando, errorCargaDatos, errorHospital, guardarHospital,
}) {
  const detalle = pagina.match(/^\/admin\/hospitales\/(\d+)$/);
  if (detalle) {
    const hospitalId = Number(detalle[1]);
    const hospital = hospitales.find((item) => item.id === hospitalId);
    if (!hospital) {
      return <section className="admin-content"><p className="form-error">No se encontro ese hospital.</p><button className="secondary-button" onClick={() => navegar('/admin/hospitales')}>Volver a hospitales</button></section>;
    }
    return <HospitalDetalle hospital={hospital} navegar={navegar} mensaje={mensajeHospital} />;
  }

  if (pagina === '/admin/hospitales') {
    return <Hospitales hospitales={hospitales} navegar={navegar} mensaje={mensajeHospital} onToggleStatus={cambiarEstadoHospital} procesando={procesando} errorCarga={errorCargaDatos} />;
  }
  return null;
}
