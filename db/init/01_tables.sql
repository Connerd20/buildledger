-- Creates the tables. The database image runs this as an administrator.
whenever sqlerror exit failure rollback
alter session set container = FREEPDB1;

-- This account owns the tables. It has no password, so nobody can log in as it.
create user buildledger_owner no authentication
  default tablespace users quota unlimited on users;

alter session set current_schema = buildledger_owner;

create table app_users (
  id        number generated always as identity primary key,
  username  varchar2(50 char) not null unique,
  role      varchar2(20 char) not null
    constraint app_users_role_ck check (role in ('PROJECT_MANAGER', 'DIRECTOR'))
);

create table projects (
  id               number generated always as identity primary key,
  name             varchar2(200 char) not null,
  original_budget  number(14,2) not null
    constraint projects_budget_ck check (original_budget > 0),
  created_at       timestamp with time zone default systimestamp not null
);

create table change_orders (
  id            number generated always as identity primary key,
  project_id    number not null references projects (id),
  requested_by  number not null references app_users (id),
  description   varchar2(1000 char) not null,
  -- Negative amounts are credits: work removed from the project.
  amount        number(14,2) not null
    constraint change_orders_amount_ck check (amount <> 0),
  status        varchar2(20 char) default 'DRAFT' not null
    constraint change_orders_status_ck
    check (status in ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED')),
  created_at    timestamp with time zone default systimestamp not null
);

-- One row per status change: who did it and when.
create table change_order_history (
  id               number generated always as identity primary key,
  change_order_id  number not null references change_orders (id),
  from_status      varchar2(20 char) not null,
  to_status        varchar2(20 char) not null,
  changed_by       number not null references app_users (id),
  changed_at       timestamp with time zone default systimestamp not null
);

-- Oracle doesn't index foreign keys by itself.
create index change_orders_project_ix on change_orders (project_id);
create index change_orders_requester_ix on change_orders (requested_by);
create index history_change_order_ix on change_order_history (change_order_id);
create index history_changed_by_ix on change_order_history (changed_by);

-- The current budget is calculated, never stored, so it can't become outdated.
create view project_budgets as
select p.id as project_id,
       p.original_budget,
       coalesce(sum(c.amount), 0) as approved_changes,
       p.original_budget + coalesce(sum(c.amount), 0) as current_budget
from projects p
left join change_orders c
  on c.project_id = p.id
 and c.status = 'APPROVED'
group by p.id, p.original_budget;

exit
