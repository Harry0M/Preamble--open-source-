import { useState, useEffect } from 'react';
import { RefreshCw, Search, TriangleAlert, RotateCcw, UserX } from 'lucide-react';
import Header from '../components/Header';

// Loads deletion records and marks those past the 7-day deadline.
async function loadRecords() {
  try {
    const res = await fetch('/api/account-deletions?limit=100');
    const data = await res.json();
    const now = Date.now();
    return (data.records || []).map(r => ({
      ...r,
      overdue: r.status !== 'completed' && !!r.deadlineAt && r.deadlineAt < now
    }));
  } catch (e) {
    console.error('Failed to load deletion records:', e);
    return [];
  }
}

const PAID_STATES = ['active', 'trialing', 'grace'];

const formatDate = (ms) => (ms ? new Date(ms).toLocaleString() : '—');

function RecordStatus({ status }) {
  const style = status === 'completed'
    ? 'bg-accent-green/10 text-accent-green border-accent-green/20'
    : status === 'in_progress'
    ? 'bg-accent-orange/10 text-accent-orange border-accent-orange/20'
    : 'bg-red-500/10 text-red-400 border-red-500/20';
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold border uppercase ${style}`}>
      {String(status || 'unknown').replace(/_/g, ' ')}
    </span>
  );
}

export default function AccountDeletion() {
  const [query, setQuery] = useState('');
  const [lookup, setLookup] = useState(null);
  const [lookupError, setLookupError] = useState(null);
  const [looking, setLooking] = useState(false);
  const [requestEmail, setRequestEmail] = useState('');
  const [confirmText, setConfirmText] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [records, setRecords] = useState([]);
  const [loadingRecords, setLoadingRecords] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    let cancelled = false;
    loadRecords().then(list => {
      if (cancelled) return;
      setRecords(list);
      setLoadingRecords(false);
    });
    return () => { cancelled = true; };
  }, [reloadKey]);

  const fetchRecords = () => {
    setLoadingRecords(true);
    setReloadKey(k => k + 1);
  };

  const runLookup = async (e) => {
    e?.preventDefault();
    const value = query.trim();
    if (!value) return;
    setLooking(true);
    setLookup(null);
    setLookupError(null);
    setConfirmText('');
    try {
      const param = value.includes('@') ? `email=${encodeURIComponent(value)}` : `uid=${encodeURIComponent(value)}`;
      const res = await fetch(`/api/account-deletions/lookup?${param}`);
      const data = await res.json();
      if (res.ok) {
        setLookup(data);
        setRequestEmail(data.authUser?.email || (value.includes('@') ? value : ''));
      } else {
        setLookupError(data.error || 'Lookup failed');
      }
    } catch {
      setLookupError('Network error.');
    } finally {
      setLooking(false);
    }
  };

  const confirmTarget = lookup?.authUser?.email || lookup?.uid || '';
  const completed = lookup?.deletionRecords?.some(r => r.id === lookup.uid && r.status === 'completed');
  const paidPlanActive = PAID_STATES.includes(lookup?.profile?.entitlement_state);
  const canRequest = !!lookup?.uid && !lookup.pendingRequest && !completed &&
    requestEmail.trim().includes('@') && confirmText.trim() === confirmTarget && !submitting;

  const submitRequest = async () => {
    if (!canRequest) return;
    setSubmitting(true);
    try {
      const res = await fetch('/api/account-deletions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ uid: lookup.uid, requestEmail: requestEmail.trim() })
      });
      const data = await res.json();
      if (res.ok) {
        alert('Deletion requested. The account is deleted in the background; check the records below.');
        setLookup(null);
        setQuery('');
        setConfirmText('');
        fetchRecords();
      } else {
        alert('Failed: ' + data.error);
      }
    } catch {
      alert('Network error.');
    } finally {
      setSubmitting(false);
    }
  };

  const retry = async (uid) => {
    if (!window.confirm(`Run the account deletion for ${uid} again?`)) return;
    try {
      const res = await fetch(`/api/account-deletions/${encodeURIComponent(uid)}/retry`, { method: 'POST' });
      const data = await res.json();
      if (res.ok) {
        alert('Retry requested.');
        fetchRecords();
      } else {
        alert('Failed: ' + data.error);
      }
    } catch {
      alert('Network error.');
    }
  };

  return (
    <div className="space-y-6">
      <Header title="Account Deletion" subtitle="Delete accounts for users who asked by email. Deletion requests must be completed within 7 days.">
        <button onClick={fetchRecords} className="p-2 bg-dark-900 hover:bg-dark-800 border border-dark-800 rounded-lg text-white">
          <RefreshCw className="w-4 h-4" />
        </button>
      </Header>

      <form onSubmit={runLookup} className="glass p-4 rounded-xl flex items-center space-x-3 text-xs">
        <input
          value={query}
          onChange={e => setQuery(e.target.value)}
          placeholder="Account email or uid"
          className="flex-1 bg-dark-900 border border-dark-800 px-3 py-2 rounded text-white focus:outline-none focus:border-accent-orange"
        />
        <button type="submit" disabled={looking || !query.trim()} className="flex items-center px-4 py-2 bg-white text-dark-950 font-bold rounded-lg disabled:opacity-40">
          <Search className="w-4 h-4 mr-1.5" />
          {looking ? 'Looking up...' : 'Look up'}
        </button>
      </form>

      {lookupError && (
        <div className="glass p-4 rounded-xl text-xs text-red-400 font-semibold">{lookupError}</div>
      )}

      {lookup && (
        <div className="glass p-6 rounded-xl space-y-4 text-xs">
          <div className="grid grid-cols-2 md:grid-cols-3 gap-4">
            <div>
              <span className="text-dark-500 font-bold block mb-1">Account</span>
              <span className="text-white font-medium">{lookup.authUser?.displayName || lookup.profile?.name || '—'}</span>
              <div className="text-dark-400">{lookup.authUser?.email || 'No Auth account'}</div>
              <div className="text-[10px] text-dark-500 font-mono mt-0.5">{lookup.uid}</div>
            </div>
            <div>
              <span className="text-dark-500 font-bold block mb-1">Preamble ID</span>
              <span className="text-white font-mono">{lookup.profile?.preambleId || '—'}</span>
            </div>
            <div>
              <span className="text-dark-500 font-bold block mb-1">Plan</span>
              <span className="text-white font-medium">{lookup.profile?.entitlement_tier || '—'}</span>
              <div className="text-dark-400">
                {lookup.profile?.entitlement_state || 'none'}{lookup.profile?.plan_id ? ` · ${lookup.profile.plan_id}` : ''}
              </div>
              {lookup.profile?.expires_at ? <div className="text-dark-500">Expires {formatDate(lookup.profile.expires_at)}</div> : null}
            </div>
          </div>

          {paidPlanActive && (
            <div className="flex items-start p-3 bg-red-500/10 border border-red-500/30 rounded-lg text-red-300">
              <TriangleAlert className="w-4 h-4 mr-2 flex-shrink-0 mt-0.5" />
              <span>
                This user has a paid plan that is {lookup.profile.entitlement_state}. Deleting the account does not cancel the
                Google Play subscription. Tell the user to cancel it in Google Play first, or they will keep being charged.
              </span>
            </div>
          )}

          {lookup.deletionRecords?.length > 0 && (
            <div className="text-dark-400">
              Existing deletion records: {lookup.deletionRecords.map(r => `${r.id} (${r.status})`).join(', ')}
            </div>
          )}

          {lookup.pendingRequest ? (
            <div className="text-accent-orange font-semibold">A deletion request for this account is already pending.</div>
          ) : completed ? (
            <div className="text-accent-green font-semibold">This account has already been deleted.</div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 border-t border-dark-800 pt-4">
              <div className="space-y-1.5">
                <label className="text-dark-500 font-bold">Request came from (email)</label>
                <input
                  value={requestEmail}
                  onChange={e => setRequestEmail(e.target.value)}
                  placeholder="sender@example.com"
                  className="w-full bg-dark-900 border border-dark-800 px-3 py-2 rounded text-white focus:outline-none focus:border-accent-orange"
                />
              </div>
              <div className="space-y-1.5">
                <label className="text-dark-500 font-bold">Type <span className="font-mono text-white">{confirmTarget}</span> to confirm</label>
                <input
                  value={confirmText}
                  onChange={e => setConfirmText(e.target.value)}
                  className="w-full bg-dark-900 border border-dark-800 px-3 py-2 rounded text-white focus:outline-none focus:border-red-500"
                />
              </div>
              <div className="md:col-span-2 flex justify-end">
                <button
                  onClick={submitRequest}
                  disabled={!canRequest}
                  className="flex items-center px-5 py-2 bg-red-500 hover:bg-red-600 disabled:opacity-40 text-white font-bold rounded-lg transition-colors"
                >
                  <UserX className="w-4 h-4 mr-1.5" />
                  {submitting ? 'Requesting...' : 'Request deletion'}
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      <div className="glass rounded-xl overflow-hidden shadow-lg">
        <div className="p-4 border-b border-dark-800 text-xs font-bold text-white uppercase tracking-wider">Deletion records</div>
        <div className="overflow-x-auto text-xs">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="bg-dark-900/60 border-b border-dark-800 text-dark-400 font-bold uppercase">
                <th className="p-4">Account</th>
                <th className="p-4">Requested</th>
                <th className="p-4">Deadline</th>
                <th className="p-4">Status</th>
                <th className="p-4">Source</th>
                <th className="p-4">RevenueCat</th>
                <th className="p-4">Record purged</th>
                <th className="p-4 text-center">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-dark-800 text-dark-300">
              {loadingRecords ? (
                <tr>
                  <td colSpan="8" className="p-10 text-center">
                    <div className="w-8 h-8 border-3 border-accent-orange border-t-transparent rounded-full animate-spin mx-auto mb-2"></div>
                    <span className="text-dark-500 font-semibold">Loading records...</span>
                  </td>
                </tr>
              ) : records.length === 0 ? (
                <tr>
                  <td colSpan="8" className="p-10 text-center text-dark-500 font-medium">No deletion records yet.</td>
                </tr>
              ) : (
                records.map(record => {
                  return (
                    <tr key={record.id} className="hover:bg-dark-900/20 transition-colors">
                      <td className="p-4">
                        <div className="font-semibold text-white">{record.email || record.displayName || '—'}</div>
                        <div className="text-[10px] text-dark-500 font-mono mt-0.5">{record.id}</div>
                      </td>
                      <td className="p-4">{formatDate(record.requestedAt)}</td>
                      <td className={`p-4 ${record.overdue ? 'text-red-400 font-bold' : ''}`}>{formatDate(record.deadlineAt)}</td>
                      <td className="p-4">
                        <RecordStatus status={record.status} />
                        {record.lastError && <div className="text-[10px] text-red-400 mt-1 max-w-[200px] truncate" title={record.lastError}>{record.lastError}</div>}
                      </td>
                      <td className="p-4">{record.source || '—'}</td>
                      <td className="p-4 font-mono">{record.steps?.revenuecat || '—'}</td>
                      <td className="p-4">{formatDate(record.purgeAtMs)}</td>
                      <td className="p-4 text-center">
                        {record.status === 'failed' && (
                          <button onClick={() => retry(record.id)} className="inline-flex items-center px-3 py-1.5 bg-dark-800 hover:bg-dark-700 text-white font-bold rounded-lg transition-colors">
                            <RotateCcw className="w-3.5 h-3.5 mr-1" />
                            Retry
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
