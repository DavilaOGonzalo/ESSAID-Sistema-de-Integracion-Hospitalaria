import React from 'react';

export default function ServiciosAsignados({ asignaciones, navegar, mensaje }) {
  return (
    <section className="admin-content">
      <div className="page-heading">
        <div><p className="eyebrow">ESPECIALIDADES POR HOSPITAL</p><h1>Asignaciones</h1><p className="heading-copy">Especialidades vinculadas a cada hospital.</p></div>
        <button className="primary-button add-button" onClick={() => navegar('/admin/servicios/asignar')}>Asignar especialidad</button>
      </div>
      {mensaje && <p className="success-message" role="status" aria-live="polite">{mensaje}</p>}
      <section className="table-card">
        <div className="table-heading"><div><h2>Especialidades asignadas</h2><p>{asignaciones.length} asignaciones registradas.</p></div></div>
        <div className="table-scroll">
          <table>
            <thead><tr><th>HOSPITAL</th><th>CÓDIGO</th><th>ESPECIALIDAD</th><th>DESCRIPCIÓN</th><th>DISPONIBILIDAD</th></tr></thead>
            <tbody>
              {asignaciones.map((item) => {
                const disponible = item.hospital_activo && item.servicio_activo;
                return <tr key={item.id}><td>{item.hospital_nombre}</td><td>Especialidad {item.servicio_numero}</td><td><strong>{item.servicio_nombre}</strong></td><td>{item.descripcion || 'Sin descripción'}</td><td><span className={`status-badge ${disponible ? '' : 'inactive-badge'}`}><i />{disponible ? 'Disponible' : 'No disponible'}</span></td></tr>;
              })}
              {asignaciones.length === 0 && <tr><td className="empty-row" colSpan="5">Todavía no hay especialidades asignadas.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
      <div className="account-form-actions"><button className="secondary-button" onClick={() => navegar('/admin/servicios')}>Volver al catálogo</button></div>
    </section>
  );
}
