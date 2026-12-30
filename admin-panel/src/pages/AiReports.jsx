import { useState, useEffect } from 'react';
import { RefreshCw, X, Trash2 } from 'lucide-react';
import Header from '../components/Header';

async function loadReports(status) {
  try {
    const res = await fetch(`/api/ai-reports?limit=100&status=${status}`);
    const data = await res.json();
    return data.reports || [];
  } catch (e) {
    console.error('Failed to load AI reports:', e);
    return [];
  }
}

const STATUSES = ['all', 'open', 'in_review', 'resolved'];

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

export default function AiReports() {
  const [reports, setReports] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filterStatus, setFilterStatus] = useState('open');
  const [selected, setSelected] = useState(null);
  const [status, setStatus] = useState('open');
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
    setAdminNote(report.adminNote || '');
  };

  const request = async (url, options, successMessage) => {
    setSaving(true);
    try {
      const res = await fetch(url, options);
      const data = await res.json();
      if (res.ok) {
        alert(successMessage);
        setSelected(null);
        fetchReports();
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
    `/api/ai-reports/${selected.id}`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ status, adminNote: adminNote.trim() })
    },
    'AI report updated.'
  );

  const deleteReport = () => {
    if (!window.confirm('Delete this resolved report permanently? This cannot be undone.')) return;
    request(`/api/ai-reports/${selected.id}`, { method: 'DELETE' }, 'Report deleted.');
  };

  return (
    <div className="space-y-6">
      <Header title="AI Reports" subtitle="AI responses that users flagged as harmful, false or inappropriate.">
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
                <th className="p-4">Response</th>
                <th className="p-4">Model</th>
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
                  <td colSpan="7" className="p-10 text-center text-dark-500 font-medium">No AI reports found for this status.</td>
                </tr>
              ) : (
                reports.map(report => (
                  <tr key={report.id} className="hover:bg-dark-900/20 transition-colors">
                    <td className="p-4"><StatusBadge status={report.status} /></td>
                    <td className="p-4 font-bold text-white capitalize">{label(report.reason)}</td>
                    <td className="p-4"><div className="max-w-[280px] truncate">{report.responseText}</div></td>
                    <td className="p-4 font-mono">{report.model || '—'}</td>
                    <td className="p-4">{report.reporterName || report.reporterEmail || 'Unknown'}</td>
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
              <h3 className="text-sm font-bold text-white uppercase tracking-wider">AI report: {label(selected.reason)}</h3>
              <button onClick={() => setSelected(null)} className="text-dark-500 hover:text-white transition-colors">
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-6 space-y-4 text-xs overflow-y-auto max-h-[70vh]">
              <div className="grid grid-cols-2 gap-4 border-b border-dark-800 pb-4">
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Reporter</span>
                  <span className="text-white font-medium">
                    {selected.reporterName || 'Unknown'} {selected.reporterEmail ? `(${selected.reporterEmail})` : ''}
                  </span>
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Model · app version</span>
                  <span className="text-white font-medium font-mono">{selected.model || '—'} · {selected.appVersionCode ?? '—'}</span>
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Conversation / message</span>
                  <span className="text-[10px] text-dark-400 font-mono break-all">{selected.conversationId} / {selected.messageId}</span>
                </div>
                <div>
                  <span className="text-dark-500 font-bold block mb-1">Submitted</span>
                  <span className="text-white font-medium">{formatDate(selected.createdAt)}</span>
                </div>
              </div>

              <div className="space-y-1">
                <span className="text-dark-500 font-bold block">Prompt</span>
                <pre className="p-3 bg-dark-900 border border-dark-800 text-dark-300 rounded leading-relaxed whitespace-pre-wrap font-mono">
                  {selected.promptText || 'Not included in the report.'}
                </pre>
              </div>

              <div className="space-y-1">
                <span className="text-dark-500 font-bold block">Response</span>
                <pre className="p-3 bg-dark-900 border border-dark-800 text-dark-300 rounded leading-relaxed whitespace-pre-wrap font-mono max-h-64 overflow-y-auto">
                  {selected.responseText}
                </pre>
              </div>

              <div className="space-y-1">
                <span className="text-dark-500 font-bold block">Details from the reporter</span>
                <p className="p-3 bg-dark-900 border border-dark-800 text-dark-300 rounded leading-relaxed whitespace-pre-wrap">
                  {selected.details || <span className="italic text-dark-600">No details given.</span>}
                </p>
              </div>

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
                  <label className="text-dark-500 font-bold">Internal note</label>
                  <textarea
                    value={adminNote}
                    onChange={e => setAdminNote(e.target.value)}
                    placeholder="What you found and any prompt or model change..."
                    className="w-full bg-dark-900 border border-dark-800 px-3 py-2 rounded text-white focus:outline-none focus:border-accent-orange"
                    rows="2"
                  />
                </div>
              </div>
            </div>

            <div className="p-4 border-t border-dark-800 bg-dark-900/20 flex items-center justify-between">
              {selected.status === 'resolved' ? (
                <button onClick={deleteReport} disabled={saving} className="px-4 py-2 bg-red-500/10 border border-red-500/20 text-red-400 hover:bg-red-500 hover:text-white font-bold rounded-lg text-xs transition-colors flex items-center">
                  <Trash2 className="w-4 h-4 mr-1.5" />
                  Delete
                </button>
              ) : (
                <div />
              )}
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
