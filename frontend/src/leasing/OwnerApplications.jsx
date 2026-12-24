import { useSearchParams } from 'react-router';
import { usePageTitle } from '../shared/components/AppLayout';
import { ApplicationBadge, Avatar, BusyButton, EmptyState, LoadError, PageHeader, PageSkeleton, StatusTabs } from '../shared/components/ui';
import { useAuth } from '../shared/context/AuthContext';
import { useAction } from '../shared/hooks/useAction';
import { useApi } from '../shared/hooks/useApi';
import { formatDate, peso } from '../shared/lib/format';

export default function OwnerApplications() {
  usePageTitle('Applications');
  const { user } = useAuth();
  const isOwner = user.role === 'owner';
  const [params, setParams] = useSearchParams();
  const status = params.get('status') || 'pending';
  const { data, error, reload } = useApi(`/owner/applications/?status=${status}`);
  const { run, busyKey, justDone } = useAction();

  const approve = (app) => run(`approve-${app.id}`, `/owner/applications/${app.id}/approve/`, {
    confirm: {
      title: `Approve ${app.tenant.full_name} for ${app.unit.name}?`,
      text: 'The unit will be marked occupied and other pending applications for it will be rejected.',
      action: 'Approve tenant',
    },
    onDone: reload,
  });

  const reject = (event, app) => {
    event.preventDefault();
    const reason = new FormData(event.currentTarget).get('reason').trim();
    run(`reject-${app.id}`, `/owner/applications/${app.id}/reject/`, { body: { reason }, onDone: reload });
  };

  const emptyTitle = data?.status === 'pending' ? 'No applications waiting for review'
    : data?.status === 'all' ? 'No applications yet' : `No ${data?.status} applications`;

  return (
    <div className="grid gap-6">
      <PageHeader title="Tenant applications"
        text={`Review applications for ${isOwner ? 'your units' : 'the units you manage'}. Approving one marks the unit occupied and rejects the other pending applications for it.`} />

      {error && <LoadError error={error} />}
      {!data && !error && <PageSkeleton />}
      {data && (
        <>
          <StatusTabs tabs={data.status_tabs} current={data.status}
            onChange={(value) => setParams({ status: value })} />
          <section className="grid gap-3">
            {data.applications.map((app) => (
              <article key={app.id} className={`grid gap-4 rounded-2xl border border-line bg-white p-5 lg:grid-cols-[1fr_auto] lg:items-center${justDone(app.id) ? ' row-done' : ''}`}>
                <div className="flex min-w-0 gap-4">
                  <Avatar user={app.tenant} />
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h3 className="m-0 text-base font-bold text-slate-900">{app.tenant.full_name}</h3>
                      <ApplicationBadge status={app.status} />
                    </div>
                    <p className="m-0 mt-0.5 text-xs text-slate-500">{app.tenant.email}{app.tenant.phone && ` · ${app.tenant.phone}`}</p>
                    <p className="m-0 mt-2 text-sm text-slate-700">
                      <strong>{app.unit.property.name}</strong> · {app.unit.name} · {peso(app.unit.monthly_rent)}/mo
                    </p>
                    <p className="m-0 mt-0.5 text-xs text-slate-400">
                      Applied {formatDate(app.created_at, 'M j, Y')}
                      {app.preferred_move_in && ` · Move-in ${formatDate(app.preferred_move_in, 'M j, Y')}`}
                      {app.status === 'pending' && !app.unit.is_vacant && <> · <span className="font-semibold text-red-600">Unit is now occupied</span></>}
                    </p>
                    {app.rejection_reason && <p className="m-0 mt-2 whitespace-pre-line break-words text-xs text-slate-700"><strong>Rejection reason</strong> {app.rejection_reason}</p>}
                    {app.message && <p className="m-0 mt-2 rounded-lg bg-slate-50 px-3 py-2 text-xs leading-relaxed text-slate-600">“{app.message}”</p>}
                  </div>
                </div>
                {app.status === 'pending' && (
                  <div className="grid gap-2 lg:min-w-48">
                    <BusyButton type="button" busy={busyKey === `approve-${app.id}`} busyText="Approving…" onClick={() => approve(app)}
                      disabled={!app.unit.is_vacant} title={app.unit.is_vacant ? undefined : 'Unit is occupied'}
                      className="w-full cursor-pointer rounded-lg border-0 bg-emerald-600 px-4 py-2 text-xs font-bold text-white hover:bg-emerald-700 disabled:opacity-50">
                      Approve
                    </BusyButton>
                    <form className="grid gap-2" onSubmit={(event) => reject(event, app)}>
                      <label className="grid gap-1 text-xs text-slate-700">
                        <span>Reason for rejection</span>
                        <input name="reason" required maxLength={255}
                          className="min-w-0 rounded-lg border border-line px-2.5 py-1.5" />
                      </label>
                      <BusyButton busy={busyKey === `reject-${app.id}`} busyText="Rejecting…"
                        className="w-full cursor-pointer rounded-lg border border-red-200 bg-red-50 px-4 py-2 text-xs font-bold text-red-700 hover:bg-red-100">
                        Reject
                      </BusyButton>
                    </form>
                  </div>
                )}
              </article>
            ))}
            {data.applications.length === 0 && (
              <EmptyState icon="file" title={emptyTitle} text="Tenants' applications for your vacant units will appear here." />
            )}
          </section>
        </>
      )}
    </div>
  );
}
