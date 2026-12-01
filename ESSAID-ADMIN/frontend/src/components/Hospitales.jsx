import React from 'react';

export default function Hospitales({ hospitales, navegar, mensaje, errorCarga }) {
  return (
    <section className="admin-content">
      <div className="page-heading">
        <div>
          <p className="eyebrow">CONSULTA HOSPITALARIA</p>
          <h1>Hospitales</h1>
          <p className="heading-copy">Consulta los hospitales registrados en el sistema.</p>
        </div>
      </div>
      {mensaje && <p className="success-message" role="status" aria-live="polite">{mensaje}</p>}
      {errorCarga && <p className="form-error" role="alert">No se pudieron cargar los hospitales: {errorCarga}</p>}
      <section className="table-card">
        <div className="table-heading">
          <div><h2>Hospitales registrados</h2><p>{hospitales.length} hospitales en el sistema.</p></div>
        </div>
        <div className="table-scroll">
          <table>
            <thead><tr><th>NOMBRE</th><th>BASE DE DATOS</th><th>DIRECCION</th><th>CONTACTO</th><th>ESTADO</th><th>DETALLE</th></tr></thead>
            <tbody>
              {hospitales.map((hospital) => (
                <tr key={hospital.id}>
                  <td><strong>{hospital.nombre}</strong></td>
                  <td>{hospital.databaseName || '—'}</td>
                  <td>{hospital.direccion}</td>
                  <td>{hospital.contacto}</td>
                  <td><span className={`status-badge ${hospital.activo ? '' : 'inactive-badge'}`}><i />{hospital.activo ? 'Activo' : 'Inactivo'}</span></td>
                  <td><button className="secondary-button" onClick={() => navegar(`/admin/hospitales/${hospital.id}`)}>Ver datos</button></td>
                </tr>
              ))}
              {hospitales.length === 0 && <tr><td className="empty-row" colSpan="6">{errorCarga ? 'No se pudieron mostrar los hospitales.' : 'No hay hospitales registrados en la base de datos.'}</td></tr>}
            </tbody>
          </table>
        </div>
        <div className="table-footer">Mostrando {hospitales.length} hospitales, activos e inactivos</div>
      </section>
    </section>
  );
}
