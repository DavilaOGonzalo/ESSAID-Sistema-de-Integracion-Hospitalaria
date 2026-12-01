import React, { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';

function diaLegible(value) {
  if (!value) return '—';
  const date = new Date(`${value.slice(0, 10)}T12:00:00`);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleDateString('es-PE', { weekday: 'long', day: '2-digit', month: 'long', year: 'numeric' });
}

export default function HospitalCatalogPage({ initialResource, hospitales = [] }) {
  const isSchedule = initialResource === 'horarios';
  const [hospital, setHospital] = useState('');
  const [doctor, setDoctor] = useState('');
  const [records, setRecords] = useState([]);
  const [doctors, setDoctors] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setDoctor(''); setRecords([]); setDoctors([]); setError('');
    if (!hospital) return;
    let active = true;
    setLoading(true);
    const kind = isSchedule ? 'schedule' : 'specialty';
    const requests = [api(`/api/admin/catalogos-sincronizados/${hospital}/${kind}/`)];
    if (isSchedule) requests.push(api(`/api/admin/catalogos-sincronizados/${hospital}/doctor/`));
    Promise.all(requests)
      .then(([catalog, directory]) => {
        if (!active) return;
        setRecords(catalog.data || []);
        setDoctors(directory?.data || []);
      })
      .catch((failure) => { if (active) setError(failure.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [hospital, isSchedule]);

  const specialists = useMemo(() => [...new Set(records.map((row) => row.name?.trim()).filter(Boolean))]
    .sort((a, b) => a.localeCompare(b, 'es')), [records]);
  const filteredSchedules = useMemo(() => records.filter((row) => doctor && row.source?.doctorSubject === doctor)
    .sort((a, b) => `${a.source?.date || ''} ${a.source?.startTime || ''}`.localeCompare(`${b.source?.date || ''} ${b.source?.startTime || ''}`)), [records, doctor]);
  const fixedPatterns = useMemo(() => {
    const weekdays = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];
    const groups = new Map();
    filteredSchedules.forEach((row) => {
      const { date, startTime, endTime } = row.source || {};
      if (!date || !startTime || !endTime) return;
      const weekday = new Date(`${date.slice(0, 10)}T12:00:00`).getDay();
      const key = `${startTime}|${endTime}`;
      if (!groups.has(key)) groups.set(key, { startTime, endTime, counts: new Map() });
      const counts = groups.get(key).counts;
      counts.set(weekday, (counts.get(weekday) || 0) + 1);
    });
    return [...groups.values()].map((group) => ({
      ...group,
      days: [...group.counts.entries()].filter(([, count]) => count >= 6).map(([day]) => day),
    })).filter((group) => group.days.length > 0)
      .map((group) => `${group.days.map((day) => weekdays[day]).join(', ')} · ${group.startTime.slice(0, 5)}–${group.endTime.slice(0, 5)}`);
  }, [filteredSchedules]);
  const availableHospitals = hospitales.filter((item) => item.sourceHospital).sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));

  return <section className="admin-content catalog-page">
    <div className="page-heading"><div>
      <p className="eyebrow">SUPERVISIÓN HOSPITALARIA</p>
      <h1>{isSchedule ? 'Horarios médicos' : 'Especialidades'}</h1>
      <p className="heading-copy">Información sincronizada desde cada hospital. Consulta de solo lectura.</p>
    </div></div>
    <div className="catalog-controls">
      <label>Hospital
        <select value={hospital} onChange={(event) => setHospital(event.target.value)}>
          <option value="">Selecciona un hospital</option>
          {availableHospitals.map((item) => <option key={item.id} value={item.sourceHospital}>{item.nombre}</option>)}
        </select>
      </label>
      {isSchedule && <label>Médico
        <select value={doctor} onChange={(event) => setDoctor(event.target.value)} disabled={!hospital || loading || !!error}>
          <option value="">Selecciona un médico</option>
          {doctors.map((item) => <option key={item.sourceId} value={item.sourceId}>{item.name}</option>)}
        </select>
      </label>}
    </div>
    {isSchedule && fixedPatterns.length > 0 && <p className="heading-copy"><strong>Horario semanal fijo:</strong> {fixedPatterns.join(' · ')}</p>}
    {error && <p className="form-error" role="alert">No se pudo consultar el catálogo central: {error}</p>}
    {loading && <p role="status">Cargando información…</p>}
    <section className="table-card">
      <div className="table-heading"><div><h2>{isSchedule ? 'Horarios disponibles' : 'Especialidades médicas'}</h2>
        <p>{isSchedule ? `${filteredSchedules.length} horarios del médico seleccionado` : `${hospital ? specialists.length : 0} especialidades`}</p></div></div>
      <div className="table-scroll"><table>
        <thead><tr>{isSchedule ? <><th>DÍA</th><th>INICIO</th><th>FIN</th></> : <th>ESPECIALIDAD</th>}</tr></thead>
        <tbody>{isSchedule ? filteredSchedules.map((row) => <tr key={row.sourceId}>
          <td>{diaLegible(row.source?.date)}</td><td>{row.source?.startTime || '—'}</td><td>{row.source?.endTime || '—'}</td>
        </tr>) : specialists.map((name) => <tr key={name}><td>{name}</td></tr>)}
        {!loading && !error && (isSchedule ? filteredSchedules.length === 0 : specialists.length === 0) && <tr><td className="empty-row" colSpan={isSchedule ? 3 : 1}>
          {!hospital ? 'Selecciona un hospital.' : isSchedule && !doctor ? 'Selecciona un médico.' : 'No hay registros sincronizados para esta selección.'}
        </td></tr>}</tbody>
      </table></div>
    </section>
  </section>;
}
