import React, { useEffect, useState } from 'react';
import { api } from '../api.js';

const groups = [
  ['doctor', 'Médicos', ['name', 'sourceId', 'specialtyId']],
  ['specialty', 'Especialidades', ['name', 'sourceId']],
  ['service', 'Especialidades', ['name', 'sourceId', 'specialtyId']],
  ['site', 'Sedes', ['name', 'sourceId']],
  ['schedule', 'Horarios', ['sourceId', 'doctorId', 'serviceId']],
];
const labels = { name:'Nombre', sourceId:'ID hospitalario', specialtyId:'Especialidad', doctorId:'Médico', serviceId:'Especialidad' };

export default function HospitalCatalogSummary({ hospital, initialKind }) {
  const [data, setData] = useState({});
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  useEffect(() => {
    if (!hospital) return;
    let active = true;
    setLoading(true); setError(''); setData({});
    Promise.all(groups.map(async ([kind]) => [kind, await api(`/api/admin/catalogos-sincronizados/${hospital}/${kind}/`)]))
      .then((values) => { if (active) setData(Object.fromEntries(values)); })
      .catch((failure) => { if (active) setError(failure.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [hospital]);
  if (!hospital) return <p>Este hospital no tiene una base hospitalaria asociada.</p>;
  return <section className="hospital-catalog-summary">
    <h2>Catálogo sincronizado</h2>
    {loading && <p role="status">Cargando catálogos…</p>}
    {error && <p className="form-error" role="alert">No se pudo consultar la copia central: {error}</p>}
    {groups.map(([kind, title, columns]) => <details key={kind} className="catalog-section" open={initialKind ? kind === initialKind : undefined}>
      <summary>{title} <span>{data[kind]?.count ?? '—'}</span></summary>
      {data[kind] && <div className="table-scroll"><table><thead><tr>{columns.map((field) => <th key={field}>{labels[field]}</th>)}</tr></thead>
        <tbody>{data[kind].data.map((row) => <tr key={row.sourceId}>{columns.map((field) => <td key={field}>{row[field] ?? '—'}</td>)}</tr>)}
          {!data[kind].count && <tr><td colSpan={columns.length}>Sin registros sincronizados.</td></tr>}
        </tbody></table></div>}
    </details>)}
  </section>;
}
