import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Search, Eye, ArrowLeft, ArrowRight, RefreshCw, Clock, RotateCcw } from 'lucide-react';
import Header from '../components/Header';

const ACTIVITY_FILTERS = [
  { id: 'all', label: 'All Users' },
  { id: 'now', label: 'Active Now (5m)', live: true },
  { id: '1h', label: 'Last 1h' },
  { id: 'today', label: 'Active Today' },
  { id: '7d', label: 'Last 7 Days' },
  { id: '30d', label: 'Last 30 Days' },
  { id: 'inactive', label: 'Inactive (30d+)' },
];

function formatActivity(timestamp, nowMs) {
  if (!timestamp) {
    return { text: 'Never', subtext: null, exact: 'No sync recorded', color: 'text-dark-500', isLive: false };
  }
  const diff = Math.max(0, nowMs - timestamp);
  const exact = new Date(timestamp).toLocaleString();

  if (diff < 60 * 1000) {
    return { text: 'Just now', subtext: 'Active Now', exact, color: 'text-green-400 font-bold', isLive: true };
  }
  if (diff < 5 * 60 * 1000) {
    const mins = Math.floor(diff / (60 * 1000));
    return { text: `${mins}m ago`, subtext: 'Active Now', exact, color: 'text-green-400 font-bold', isLive: true };
  }
  if (diff < 60 * 60 * 1000) {
    const mins = Math.floor(diff / (60 * 1000));
    return { text: `${mins}m ago`, subtext: 'Today', exact, color: 'text-emerald-400 font-semibold', isLive: false };
  }
  if (diff < 24 * 60 * 60 * 1000) {
    const hours = Math.floor(diff / (60 * 60 * 1000));
    return { text: `${hours}h ago`, subtext: 'Today', exact, color: 'text-accent-blue font-semibold', isLive: false };
  }
  if (diff < 7 * 24 * 60 * 60 * 1000) {
    const days = Math.floor(diff / (24 * 60 * 60 * 1000));
    return { text: `${days}d ago`, subtext: null, exact, color: 'text-dark-300', isLive: false };
  }
  const date = new Date(timestamp);
  return {
    text: date.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' }),
    subtext: null,
    exact,
    color: 'text-dark-400',
    isLive: false,
  };
}

export default function Users() {
  const [search, setSearch] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [filterActivity, setFilterActivity] = useState('all');
  const [sortBy, setSortBy] = useState('latest_active');
  const [filterStatus, setFilterStatus] = useState('all');
  const [filterGender, setFilterGender] = useState('all');
  const [filterVersion, setFilterVersion] = useState('all');
  const [refreshTick, setRefreshTick] = useState(0);

  // Pagination State
  const [limit] = useState(20);
  const [pageHistory, setPageHistory] = useState([null]); // starts with null (page 1)
  const [currentPageIndex, setCurrentPageIndex] = useState(0);

  const [result, setResult] = useState(() => ({
    key: null,
    users: [],
    nextOffsetId: null,
    error: null,
    renderedAt: Date.now(),
  }));

  const navigate = useNavigate();

  const currentCursor = pageHistory[currentPageIndex] ?? null;
  const trimmedSearch = debouncedSearch.trim();
  const requestKey = `${limit}|${currentCursor ?? ''}|${filterActivity}|${sortBy}|${filterStatus}|${filterGender}|${filterVersion}|${trimmedSearch}|${refreshTick}`;
  const loading = result.key !== requestKey;
  const users = result.users;
  const nextOffsetId = result.nextOffsetId;
  const error = result.error;
  const renderedAt = result.renderedAt;

  // Debounce search input and reset to page 1 when search text changes
  useEffect(() => {
    if (search === debouncedSearch) return;
    const timer = setTimeout(() => {
      setDebouncedSearch(search);
      setPageHistory([null]);
      setCurrentPageIndex(0);
    }, 300);
    return () => clearTimeout(timer);
  }, [search, debouncedSearch]);

  useEffect(() => {
    const controller = new AbortController();

    const params = new URLSearchParams({
      limit: String(limit),
      activity: filterActivity,
      sort: sortBy,
      status: filterStatus,
      gender: filterGender,
      version: filterVersion,
    });
    if (currentCursor) params.set('startAfter', currentCursor);
    if (trimmedSearch) params.set('search', trimmedSearch);

    fetch(`/api/users?${params.toString()}`, { signal: controller.signal })
      .then(async (res) => {
        const data = await res.json();
        if (!res.ok) {
          throw new Error(data.error || 'Failed to fetch users');
        }
        return data;
      })
      .then((data) => {
        setResult({
          key: requestKey,
          users: data.users || [],
          nextOffsetId: data.nextOffsetId || null,
          error: null,
          renderedAt: Date.now(),
        });
      })
      .catch((e) => {
        if (e.name === 'AbortError') return;
        console.error('Failed to fetch users:', e);
        setResult((prev) => ({
          ...prev,
          key: requestKey,
          error: e.message || 'Failed to fetch users',
        }));
      });

    return () => controller.abort();
  }, [limit, currentCursor, filterActivity, sortBy, filterStatus, filterGender, filterVersion, trimmedSearch, requestKey]);

  const resetPagination = () => {
    setPageHistory([null]);
    setCurrentPageIndex(0);
  };

  const handleActivityChange = (activityId) => {
    setFilterActivity(activityId);
    if (activityId !== 'all' && sortBy !== 'latest_active' && sortBy !== 'oldest_active') {
      setSortBy('latest_active');
    }
    resetPagination();
  };

  const handleSortChange = (nextSort) => {
    setSortBy(nextSort);
    resetPagination();
  };

  const handleStatusChange = (nextStatus) => {
    setFilterStatus(nextStatus);
    resetPagination();
  };

  const handleGenderChange = (nextGender) => {
    setFilterGender(nextGender);
    resetPagination();
  };

  const handleVersionChange = (nextVersion) => {
    setFilterVersion(nextVersion);
    resetPagination();
  };

  const handleResetFilters = () => {
    setSearch('');
    setDebouncedSearch('');
    setFilterActivity('all');
    setSortBy('latest_active');
    setFilterStatus('all');
    setFilterGender('all');
    setFilterVersion('all');
    resetPagination();
  };

  const hasActiveFilters =
    search.trim() !== '' ||
    filterActivity !== 'all' ||
    sortBy !== 'latest_active' ||
    filterStatus !== 'all' ||
    filterGender !== 'all' ||
    filterVersion !== 'all';

  const handleNextPage = () => {
    if (!nextOffsetId) return;

    const nextIndex = currentPageIndex + 1;
    if (pageHistory.length <= nextIndex) {
      setPageHistory(prev => [...prev, nextOffsetId]);
    }
    setCurrentPageIndex(nextIndex);
  };

  const handlePrevPage = () => {
    if (currentPageIndex === 0) return;
    setCurrentPageIndex(currentPageIndex - 1);
  };

  return (
    <div className="space-y-6">
      <Header title="Users" subtitle="Inspect user profiles, database sync metrics, active client versions, and credentials.">
        <button
          onClick={() => setRefreshTick(t => t + 1)}
          disabled={loading}
          className="flex items-center px-3.5 py-2 bg-dark-900 hover:bg-dark-800 border border-dark-800 text-white text-xs font-bold rounded-lg transition-colors disabled:opacity-50"
          title="Refresh users list"
        >
          <RefreshCw className={`w-3.5 h-3.5 mr-2 ${loading ? 'animate-spin' : ''}`} />
          Refresh
        </button>
      </Header>

      {/* Filters Card */}
      <div className="glass p-5 rounded-xl space-y-4">
        {/* Latest Active Quick Filter Pills */}
        <div className="flex flex-wrap items-center gap-2">
          <span className="flex items-center text-[11px] text-dark-500 font-bold uppercase tracking-wider mr-1">
            <Clock className="w-3.5 h-3.5 mr-1.5 text-accent-orange" />
            Activity:
          </span>
          {ACTIVITY_FILTERS.map((item) => {
            const selected = filterActivity === item.id;
            return (
              <button
                key={item.id}
                onClick={() => handleActivityChange(item.id)}
                className={`inline-flex items-center px-3 py-1.5 rounded-lg text-xs font-bold transition-all ${
                  selected
                    ? 'bg-white text-dark-950 shadow'
                    : 'bg-dark-900/80 border border-dark-800 text-dark-400 hover:text-white hover:bg-dark-800'
                }`}
              >
                {item.live && (
                  <span
                    className={`w-2 h-2 rounded-full mr-1.5 ${
                      selected ? 'bg-green-600' : 'bg-green-400 pulse-dot'
                    }`}
                  />
                )}
                {item.label}
              </button>
            );
          })}
        </div>

        {/* Search & Secondary Filters Row */}
        <div className="flex flex-wrap gap-3 items-center pt-3 border-t border-dark-800/80">
          <div className="flex-1 min-w-[240px] relative">
            <Search className="absolute left-3 top-3 w-4 h-4 text-dark-500" />
            <input
              type="text"
              value={search}
              onChange={e => setSearch(e.target.value)}
              placeholder="Search by email, name, or UID..."
              className="w-full bg-dark-900 border border-dark-800 text-xs text-white placeholder-dark-500 pl-10 pr-4 py-2.5 rounded-lg focus:outline-none focus:border-accent-orange transition-colors"
            />
          </div>

          <div className="flex gap-3 flex-wrap items-center">
            <select
              value={sortBy}
              onChange={e => handleSortChange(e.target.value)}
              className="bg-dark-900 border border-dark-800 text-xs text-white px-3 py-2.5 rounded-lg focus:outline-none focus:border-accent-orange"
            >
              <option value="latest_active">Sort: Latest Active</option>
              <option value="oldest_active">Sort: Oldest Active</option>
              <option value="recently_updated" disabled={filterActivity !== 'all'}>
                Sort: Recently Updated
              </option>
              <option value="most_tasks" disabled={filterActivity !== 'all'}>
                Sort: Most Tasks
              </option>
            </select>

            <select
              value={filterStatus}
              onChange={e => handleStatusChange(e.target.value)}
              className="bg-dark-900 border border-dark-800 text-xs text-white px-3 py-2.5 rounded-lg focus:outline-none focus:border-accent-orange"
            >
              <option value="all">All Status</option>
              <option value="active">Not Blocked</option>
              <option value="blocked">Blocked</option>
            </select>

            <select
              value={filterGender}
              onChange={e => handleGenderChange(e.target.value)}
              className="bg-dark-900 border border-dark-800 text-xs text-white px-3 py-2.5 rounded-lg focus:outline-none focus:border-accent-orange"
            >
              <option value="all">All Genders</option>
              <option value="male">Male</option>
              <option value="female">Female</option>
              <option value="other">Other</option>
            </select>

            <select
              value={filterVersion}
              onChange={e => handleVersionChange(e.target.value)}
              className="bg-dark-900 border border-dark-800 text-xs text-white px-3 py-2.5 rounded-lg focus:outline-none focus:border-accent-orange"
            >
              <option value="all">All App Versions</option>
              <option value="modern">V2 (Code 8+)</option>
              <option value="legacy">V1 (Code 1-7)</option>
            </select>

            {hasActiveFilters && (
              <button
                onClick={handleResetFilters}
                className="inline-flex items-center px-3 py-2.5 bg-dark-800 hover:bg-dark-700 text-dark-300 hover:text-white text-xs font-bold rounded-lg transition-colors"
                title="Reset all filters"
              >
                <RotateCcw className="w-3.5 h-3.5 mr-1.5" />
                Reset
              </button>
            )}
          </div>
        </div>
      </div>

      {/* Users Table */}
      <div className="glass rounded-xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="bg-dark-900/60 border-b border-dark-800 text-dark-400 font-bold uppercase tracking-wider">
                <th className="p-4">Email / Name</th>
                <th className="p-4">User ID</th>
                <th className="p-4">Gender / Age</th>
                <th className="p-4">App Version</th>
                <th className="p-4">Task Count</th>
                <th className="p-4">Status</th>
                <th className="p-4">Last Active</th>
                <th className="p-4 text-center">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-dark-800 text-dark-300">
              {loading ? (
                <tr>
                  <td colSpan="8" className="p-10 text-center">
                    <div className="w-8 h-8 border-3 border-accent-orange border-t-transparent rounded-full animate-spin mx-auto mb-2"></div>
                    <span className="text-dark-500 font-medium">Loading users...</span>
                  </td>
                </tr>
              ) : error ? (
                <tr>
                  <td colSpan="8" className="p-10 text-center text-red-400 font-medium">
                    {error}
                  </td>
                </tr>
              ) : users.length === 0 ? (
                <tr>
                  <td colSpan="8" className="p-10 text-center text-dark-500 font-medium">
                    No users match the selected filters.
                  </td>
                </tr>
              ) : (
                users.map(user => {
                  const activity = formatActivity(user.lastSeenAt, renderedAt);
                  return (
                    <tr key={user.uid} className="hover:bg-dark-900/35 transition-colors">
                      <td className="p-4">
                        <div className="font-semibold text-white truncate max-w-[180px]">
                          {user.displayName !== 'N/A' ? user.displayName : user.email}
                        </div>
                        {user.displayName !== 'N/A' && (
                          <div className="text-[10px] text-dark-500 mt-0.5 truncate max-w-[180px]">
                            {user.email}
                          </div>
                        )}
                      </td>
                      <td className="p-4 font-mono text-[10px] text-dark-500">
                        {user.uid.substring(0, 16)}...
                      </td>
                      <td className="p-4">
                        <span className="capitalize">{user.gender || '—'}</span>
                        {user.age && <span className="text-dark-500"> · {user.age} yrs</span>}
                      </td>
                      <td className="p-4">
                        <span className={`px-2 py-0.5 rounded text-[10px] font-bold border ${
                          user.appVersionCode >= 8 
                            ? 'bg-accent-green/10 border-accent-green/20 text-accent-green' 
                            : 'bg-dark-800 border-dark-700 text-dark-400'
                        }`}>
                          Code {user.appVersionCode || '?' } ({user.appVersionName})
                        </span>
                      </td>
                      <td className="p-4 font-semibold text-white">{user.taskCount}</td>
                      <td className="p-4">
                        <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold ${
                          user.blocked 
                            ? 'bg-red-500/10 text-red-400 border border-red-500/20' 
                            : 'bg-green-500/10 text-green-400 border border-green-500/20'
                        }`}>
                          {user.blocked ? 'Blocked' : 'Active'}
                        </span>
                      </td>
                      <td className="p-4" title={activity.exact}>
                        <div className="flex items-center space-x-2">
                          {activity.isLive && (
                            <span className="w-2.5 h-2.5 rounded-full bg-green-400 pulse-dot flex-shrink-0" />
                          )}
                          <div>
                            <div className={activity.color}>{activity.text}</div>
                            {activity.subtext && (
                              <div className="text-[10px] text-dark-500">{activity.subtext}</div>
                            )}
                          </div>
                        </div>
                      </td>
                      <td className="p-4 text-center">
                        <button
                          onClick={() => navigate(`/users/${user.uid}`)}
                          className="p-1.5 bg-dark-800 hover:bg-dark-700 text-white rounded transition-colors"
                          title="View user details"
                        >
                          <Eye className="w-4 h-4" />
                        </button>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination Controls Footer */}
        <div className="p-4 border-t border-dark-800 bg-dark-900/30 flex items-center justify-between text-xs">
          <span className="text-dark-500 font-semibold uppercase">
            Page {currentPageIndex + 1} · Showing {users.length} user{users.length === 1 ? '' : 's'}
          </span>
          <div className="flex space-x-2">
            <button
              onClick={handlePrevPage}
              disabled={currentPageIndex === 0 || loading}
              className="flex items-center px-3.5 py-2 bg-dark-800 hover:bg-dark-700 disabled:opacity-40 text-white font-bold rounded-lg transition-colors"
            >
              <ArrowLeft className="w-4 h-4 mr-1.5" />
              Previous
            </button>
            <button
              onClick={handleNextPage}
              disabled={!nextOffsetId || loading}
              className="flex items-center px-3.5 py-2 bg-dark-800 hover:bg-dark-700 disabled:opacity-40 text-white font-bold rounded-lg transition-colors"
            >
              Next
              <ArrowRight className="w-4 h-4 ml-1.5" />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
