import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { RefreshCw, X, Trash2, Ban, Eraser } from 'lucide-react';
import Header from '../components/Header';

async function loadReports(status) {
  try {
    const res = await fetch(`/api/abuse-reports?limit=100&status=${status}`);
    const data = await res.json();
    return data.reports || [];
  } catch (e) {
    console.error('Failed to load abuse reports:', e);
    return [];
  }
}

const STATUSES = ['all', 'open', 'in_review', 'resolved'];
const RESOLUTIONS = ['no_action', 'content_removed', 'user_warned', 'user_suspended'];
const REMOVABLE_CONTEXTS = ['shared_task', 'circle'];

const label = (value) => String(value || '').replace(/_/g, ' ');
const formatDate = (ms) => (ms ? new Date(ms).toLocaleString() : '—');

function StatusBadge({ status }) {
  const style = status === 'resolved'
    ? 'bg-accent-green/10 text-accent-green border-accent-green/20'
    : status === 'in_review'
    ? 'bg-accent-orange/10 text-accent-orange border-accent-orange/20'
    : 'bg-red-500/10 text-red-400 border-red-500/20';
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold border uppercase ${style}`}>
      {label(status || 'open')}
    </span>
  );
}

export default function AbuseReports() {
  const [reports, setReports] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filterStatus, setFilterStatus] = useState('open');
  const [selected, setSelected] = useState(null);
  const [status, setStatus] = useState('open');
  const [resolution, setResolution] = useState('');
  const [adminNote, setAdminNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    let cancelled = false;
    loadReports(filterStatus).then(list => {
      if (cancelled) return;
      setReports(list);
      setLoading(false);
    });
    return () => { cancelled = true; };
  }, [filterStatus, reloadKey]);

  const fetchReports = () => {
    setLoading(true);
    setReloadKey(k => k + 1);
  };

  const changeFilter = (s) => {
    setLoading(true);
    setFilterStatus(s);
  };

  const openDetail = (report) => {
    setSelected(report);
    setStatus(report.status || 'open');
    setResolution(report.resolution || '');
    setAdminNote(report.adminNote || '');
  };

  const closeAndRefresh = () => {
    setSelected(null);
    fetchReports();
  };

  const request = async (url, options, successMessage) => {
    setSaving(true);
    try {
      const res = await fetch(url, options);
      const data = await res.json();
      if (res.ok) {
        alert(successMessage);
        closeAndRefresh();
      } else {
        alert('Failed: ' + data.error);
      }
    } catch {
      alert('Network error.');
    } finally {
      setSaving(false);
    }
  };

  const saveStatus = () => request(
    `/api/abuse-reports/${selected.id}`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ status, resolution: resolution || null, adminNote: adminNote.trim() })
    },
    'Abuse report updated.'
  );

  const removeContent = () => {
    const what = selected.contextType === 'circle' ? 'circle' : 'shared task';
    if (!window.confirm(`Delete this ${what} for every member and resolve the report as "content removed"? This cannot be undone.`)) return;
    request(
      `/api/abuse-reports/${selected.id}/remove-content`,
      { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ adminNote: adminNote.trim() }) },
      'Content removed and report resolved.'
    );
  };

  const suspendUser = async () => {
    if (!window.confirm(`Suspend ${selected.reportedName || selected.reportedUid}? Their account will be disabled.`)) return;
    setSaving(true);
    try {
      const res = await fetch(`/api/users/${selected.reportedUid}/block`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ blocked: true })
      });
      const data = await res.json();
      if (res.ok) {
        alert('User suspended. Set the resolution to "user suspended" and save to close the report.');
        setResolution('user_suspended');
      } else {
        alert('Failed: ' + data.error);
      }
    } catch {
      alert('Network error.');
    } finally {
      setSaving(false);
    }
  };

  const deleteReport = () => {
    if (!window.confirm('Delete this resolved report permanently? This cannot be undone.')) return;
    request(`/api/abuse-reports/${selected.id}`, { method: 'DELETE' }, 'Report deleted.');
  };

  return (
    <div className="space-y-6">
      <Header title="Abuse Reports" subtitle="Review reports about users, shared tasks and circles. Remove content or suspend accounts.">
        <button onClick={fetchReports} className="p-2 bg-dark-900 hover:bg-dark-800 border border-dark-800 rounded-lg text-white">
          <RefreshCw className="w-4 h-4" />
        </button>
      </Header>

      <div className="glass p-3 rounded-xl flex items-center space-x-2 text-xs">
        <span className="text-dark-500 font-bold uppercase tracking-wider px-2">Filter Status:</span>
        {STATUSES.map(s => (
          <button
            key={s}
            onClick={() => changeFilter(s)}
            className={`px-3 py-1.5 font-bold uppercase tracking-wider rounded-lg transition-all ${
              filterStatus === s ? 'bg-white text-dark-950 shadow' : 'text-dark-400 hover:text-white hover:bg-dark-800'
            }`}
          >
            {label(s)}
          </button>
        ))}
      </div>

      <div className="glass rounded-xl overflow-hidden shadow-lg">
        <div className="overflow-x-auto text-xs">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="bg-dark-900/60 border-b border-dark-800 text-dark-400 font-bold uppercase">
                <th className="p-4">Status</th>
                <th className="p-4">Reason</th>
                <th className="p-4">Reported user</th>
                <th className="p-4">Context</th>
                <th className="p-4">Reporter</th>
                <th className="p-4">Submitted</th>
                <th className="p-4 text-center">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-dark-800 text-dark-300">
              {loading ? (
                <tr>
                  <td colSpan="7" className="p-10 text-center">
                    <div className="w-8 h-8 border-3 border-accent-orange border-t-transparent rounded-full animate-spin mx-auto mb-2"></div>
                    <span className="text-dark-500 font-semibold">Loading reports...</span>
                  </td>
                </tr>
              ) : reports.length === 0 ? (
                <tr>
                  <td colSpan="7" className="p-10 text-center text-dark-500 font-medium">No abuse reports found for this status.</td>
                </tr>
              ) : (
                reports.map(report => (
                  <tr key={report.id} className="hover:bg-dark-900/20 transition-colors">
                    <td className="p-4"><StatusBadge status={report.status} /></td>
                    <td className="p-4 font-bold text-white capitalize">{label(report.reason)}</td>
                    <td className="p-4">
                      <div className="font-semibold text-white">{report.reportedName || 'Unknown'}</div>
                      <div className="text-[10px] text-dark-500 font-mono mt-0.5">{report.reportedPreambleId || report.reportedUid}</div>
                    </td>
                    <td className="p-4 capitalize">{label(report.contextType)}</td>
                    <td className="p-4">{report.reporterDeleted ? <span className="italic text-dark-500">Deleted account</span> : (report.reporterName || report.reporterEmail || 'Unknown')}</td>
                    <td className="p-4">{formatDate(report.createdAt)}</td>
                    <td className="p-4 text-center">
                      <button onClick={() => openDetail(report)} className="px-3 py-1.5 bg-dark-800 hover:bg-dark-700 text-white font-bold rounded-lg transition-colors">
                        Review
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {selected && (
        <div className="fixed inset-0 bg-dark-950/75 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-fade-in">
          <div className="glass w-full max-w-2xl rounded-2xl shadow-2xl overflow-hidden animate-scale-in">
            <div className="p-4 border-b border-dark-800 bg-dark-900/40 flex items-center justify-between">
              <h3 className="text-sm font-bold text-white uppercase tracking-wider">
                Abuse report: {label(selected.reason)}
              </h3>
              <button onClick={() => setSelected(null)} className="text-dark-500 hover:text-white transition-colors">
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-4 text-xs overflow-y-auto max-h-[70vh]">
              <div className="grid grid-cols-2 gap-4 border-b border-dark-800 pb-4">
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Reporter</span>
                  {selected.reporterDeleted ? (
                    <span className="italic text-dark-500">Deleted account</span>
                  ) : (
                    <span className="text-white font-medium">
                      {selected.reporterName || 'Unknown'} {selected.reporterEmail ? `(${selected.reporterEmail})` : ''}
                    </span>
                  )}
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Reported user</span>
                  {selected.reportedAccountDeletedAt ? (
                    <span className="italic text-dark-500">Deleted account ({selected.reportedName || selected.reportedUid})</span>
                  ) : (
                    <Link to={`/users/${selected.reportedUid}`} className="text-accent-orange font-semibold hover:underline">
                      {selected.reportedName || selected.reportedUid}
                    </Link>
                  )}
                  <div className="text-[10px] text-dark-500 font-mono mt-0.5">{selected.reportedPreambleId || '—'} · {selected.reportedUid}</div>
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Context</span>
                  <span className="text-white font-medium capitalize">{label(selected.contextType)}</span>
                  {selected.contextId && <div className="text-[10px] text-dark-500 font-mono mt-0.5">{selected.contextId}</div>}
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Submitted</span>
                  <span className="text-white font-medium">{formatDate(selected.createdAt)}</span>
                  {selected.alsoBlocked && <div className="text-[10px] text-dark-500 mt-0.5">Reporter also blocked this user</div>}
                </div>
              </div>

              {selected.contextSnapshot && (
                <div className="space-y-1">
                  <span className="text-dark-500 font-bold block">Content snapshot</span>
                  <div className="p-3 bg-dark-900 border border-dark-800 text-dark-300 rounded leading-relaxed whitespace-pre-wrap">
                    {selected.contextSnapshot.name && <div className="font-bold text-white">{selected.contextSnapshot.name}</div>}
                    {selected.contextSnapshot.title && <div className="font-bold text-white">{selected.contextSnapshot.title}</div>}
                    {selected.contextSnapshot.description && <div className="mt-1">{selected.contextSnapshot.description}</div>}
                  </div>
                </div>
              )}

              <div className="space-y-1">
                <span className="text-dark-500 font-bold block">Details from the reporter</span>
                <p className="p-3 bg-dark-900 border border-dark-800 text-dark-300 rounded leading-relaxed whitespace-pre-wrap">
                  {selected.details || <span className="italic text-dark-600">No details given.</span>}
                </p>
              </div>

              {selected.status === 'resolved' && (
                <div className="text-dark-500">
                  Resolved {formatDate(selected.resolvedAt)}{selected.purgeAtMs ? ` · purged ${formatDate(selected.purgeAtMs)}` : ''}
                </div>
              )}

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 border-t border-dark-800 pt-4">
                <div className="space-y-1.5">
                  <label className="text-dark-500 font-bold">Status</label>
                  <select value={status} onChange={e => setStatus(e.target.value)} className="w-full bg-dark-900 border border-dark-800 text-white px-3 py-2 rounded focus:outline-none">
                    <option value="open">Open</option>
                    <option value="in_review">In review</option>
                    <option value="resolved">Resolved</option>
                  </select>
                </div>
                <div className="space-y-1.5">
                  <label className="text-dark-500 font-bold">Resolution</label>
                  <select value={resolution} onChange={e => setResolution(e.target.value)} className="w-full bg-dark-900 border border-dark-800 text-white px-3 py-2 rounded focus:outline-none">
                    <option value="">None</option>
                    {RESOLUTIONS.map(r => <option key={r} value={r} className="capitalize">{label(r)}</option>)}
                  </select>
                </div>
                <div className="space-y-1.5 md:col-span-2">
                  <label className="text-dark-500 font-bold">Internal note</label>
                  <textarea
                    value={adminNote}
                    onChange={e => setAdminNote(e.target.value)}
                    placeholder="What you checked and why you decided this..."
                    className="w-full bg-dark-900 border border-dark-800 px-3 py-2 rounded text-white focus:outline-none focus:border-accent-orange"
                    rows="2"
                  />
                </div>
              </div>
            </div>

            <div className="p-4 border-t border-dark-800 bg-dark-900/20 flex items-center justify-between">
              <div className="flex space-x-2">
                {REMOVABLE_CONTEXTS.includes(selected.contextType) && selected.contextId && (
                  <button onClick={removeContent} disabled={saving} className="px-3 py-2 bg-red-500/10 border border-red-500/20 text-red-400 hover:bg-red-500 hover:text-white font-bold rounded-lg text-xs transition-colors flex items-center">
                    <Eraser className="w-4 h-4 mr-1.5" />
                    Remove content
                  </button>
                )}
                {!selected.reportedAccountDeletedAt && (
                  <button onClick={suspendUser} disabled={saving} className="px-3 py-2 bg-red-500/10 border border-red-500/20 text-red-400 hover:bg-red-500 hover:text-white font-bold rounded-lg text-xs transition-colors flex items-center">
                    <Ban className="w-4 h-4 mr-1.5" />
                    Suspend user
                  </button>
                )}
                {selected.status === 'resolved' && (
                  <button onClick={deleteReport} disabled={saving} className="px-3 py-2 bg-dark-800 hover:bg-dark-700 text-dark-300 font-bold rounded-lg text-xs transition-colors flex items-center">
                    <Trash2 className="w-4 h-4 mr-1.5" />
                    Delete
                  </button>
                )}
              </div>
              <div className="flex space-x-2">
                <button onClick={() => setSelected(null)} className="px-4 py-2 bg-dark-800 hover:bg-dark-700 text-white font-bold rounded-lg text-xs">
                  Cancel
                </button>
                <button onClick={saveStatus} disabled={saving} className="px-5 py-2 bg-accent-green hover:bg-accent-green/80 disabled:opacity-50 text-white font-bold rounded-lg text-xs transition-colors">
                  {saving ? 'Saving...' : 'Save'}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
