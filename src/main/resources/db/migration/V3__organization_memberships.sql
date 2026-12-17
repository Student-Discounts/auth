create table organization_memberships (
    id uuid primary key,
    user_id uuid not null references users(id),
    organization_id uuid not null,
    evidence varchar(500) not null,
    status varchar(12) not null default 'REQUESTED',
    created_at timestamptz not null default now(),
    decided_by uuid references users(id),
    decided_at timestamptz,
    decision_reason varchar(500),
    check ((status = 'REQUESTED' and decided_by is null and decided_at is null and decision_reason is null)
        or (status in ('VERIFIED','REJECTED') and decided_by is not null and decided_by <> user_id
            and decided_at is not null and decision_reason is not null))
);
create unique index membership_active_pair on organization_memberships(user_id, organization_id)
    where status in ('REQUESTED','VERIFIED');
create index membership_by_owner on organization_memberships(user_id, created_at desc, id);
create index membership_queue on organization_memberships(created_at, id) where status = 'REQUESTED';

alter table identity_audit_events drop constraint identity_audit_events_action_check;
alter table identity_audit_events add constraint identity_audit_events_action_check
    check (action in ('ROLE_GRANTED', 'ROLE_REVOKED', 'ACCOUNT_BLOCKED', 'ACCOUNT_UNBLOCKED',
                      'SESSIONS_REVOKED', 'MEMBERSHIP_DECIDED'));
