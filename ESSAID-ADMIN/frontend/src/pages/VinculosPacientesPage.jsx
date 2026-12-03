import React, { useState } from 'react';

const HOSPITALES = {
  'HOSPITAL-1': 'Hospital Nacional Arzobispo Loayza',
  'HOSPITAL-2': 'Hospital Nacional Cayetano Heredia',
  'HOSPITAL-3': 'Hospital Nacional Dos de Mayo',
};

function fecha(valor) {
  if (!valor) return 'No registrada';
  if (/^\d{4}-\d{2}-\d{2}$/.test(String(valor))) {
    const [year, month, day] = String(valor).split('-').map(Number);
    return new Date(year, month - 1, day).toLocaleDateString('es-PE');
  }
  const date = new Date(valor);
  return Number.isNaN(date.getTime()) ? String(valor) : date.toLocaleString('es-PE');
}

export default function VinculosPacientesPage({ solicitudes, cargando, error, mensaje, onActualizar, onAprobar, procesando }) {
  const [seleccionada, setSeleccionada] = useState(null);
  const [referencia, setReferencia] = useState('');
  const [confirmado, setConfirmado] = useState(false);

  function abrirVerificacion(solicitud) {
    setSeleccionada(solicitud);
    setReferencia('');
    setConfirmado(false);
  }

  async function confirmar() {
    if (!seleccionada || !confirmado || referencia.trim().length < 3) return;
    const ok = await onAprobar(seleccionada.id, referencia.trim());
    if (ok) setSeleccionada(null);
  }

  return (
    <section className="admin-content">
      <div className="page-heading">
        <div><h1>Vínculos de pacientes</h1><p>Revisa la identidad y vincula al paciente con el hospital que eligió.</p></div>
        <button className="secondary-button" type="button" onClick={onActualizar} disabled={cargando || procesando}>Actualizar</button>
      </div>
      {error && <div className="form-error" role="alert">{error}</div>}
      {mensaje && <div className="form-success" role="status">{mensaje}</div>}
      {cargando ? <p className="muted-copy">Cargando solicitudes…</p> : solicitudes.length === 0 ? (
        <div className="public-schedule-empty">No hay solicitudes pendientes de verificación.</div>
      ) : (
        <div className="table-card table-scroll">
          <table className="admin-table">
            <thead><tr><th>Paciente</th><th>Documento</th><th>Hospital</th><th>Solicitud</th><th>Contacto</th><th>Acción</th></tr></thead>
            <tbody>{solicitudes.map((solicitud) => (
              <tr key={solicitud.id}>
                <td><strong>{solicitud.name}</strong><br /><span className="muted-copy">Nacimiento: {fecha(solicitud.birthDate)}</span></td>
                <td>{solicitud.documentType || 'Documento'} · {solicitud.document}</td>
                <td>{HOSPITALES[solicitud.hospital] || solicitud.hospital}</td>
                <td>{fecha(solicitud.requestedAt)}</td>
                <td>{solicitud.email}<br />{solicitud.phone}</td>
                <td><button className="primary-button" type="button" disabled={procesando} onClick={() => abrirVerificacion(solicitud)}>Verificar y vincular</button></td>
              </tr>
            ))}</tbody>
          </table>
        </div>
      )}

      {seleccionada && (
        <div className="modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget && !procesando) setSeleccionada(null); }}>
          <section className="account-modal" role="dialog" aria-modal="true" aria-labelledby="verify-link-title">
            <button className="modal-close" type="button" onClick={() => setSeleccionada(null)} disabled={procesando} aria-label="Cerrar">×</button>
            <h2 id="verify-link-title">Verificar identidad del paciente</h2>
            <p className="modal-copy"><strong>{seleccionada.name}</strong> · {seleccionada.documentType || 'Documento'} {seleccionada.document}</p>
            <p>{HOSPITALES[seleccionada.hospital] || seleccionada.hospital}</p>
            <p className="muted-copy">Al confirmar, se consultará el hospital. Si no existe una ficha coincidente, se creará una ficha demográfica mínima con esta identidad. No se copiarán datos médicos declarados por el paciente.</p>
            <div className="modal-form"><label>Referencia de verificación
              <input value={referencia} onChange={(event) => setReferencia(event.target.value)} maxLength={160} placeholder="Ej.: DNI cotejado presencialmente" />
            </label></div>
            <label className="verification-check"><input type="checkbox" checked={confirmado} onChange={(event) => setConfirmado(event.target.checked)} /> Confirmo que cotejé la identidad según el procedimiento del hospital.</label>
            <div className="modal-actions">
              <button className="secondary-button" type="button" onClick={() => setSeleccionada(null)} disabled={procesando}>Volver</button>
              <button className="primary-button" type="button" onClick={confirmar} disabled={procesando || !confirmado || referencia.trim().length < 3}>{procesando ? 'Verificando…' : 'Confirmar vínculo'}</button>
            </div>
          </section>
        </div>
      )}
    </section>
  );
}
