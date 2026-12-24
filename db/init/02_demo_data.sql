-- Made-up people and projects for trying out the API.
whenever sqlerror exit failure rollback
alter session set container = FREEPDB1;
alter session set current_schema = buildledger_owner;

insert into app_users (username, role) values ('maria', 'PROJECT_MANAGER');
insert into app_users (username, role) values ('sam', 'PROJECT_MANAGER');
insert into app_users (username, role) values ('dana', 'DIRECTOR');

insert into projects (name, original_budget) values ('Lakeside Warehouse', 500000);
insert into projects (name, original_budget) values ('Elm Street Clinic', 250000);
insert into projects (name, original_budget) values ('McDonalds Franchise', 100000);

insert into change_orders (project_id, requested_by, description, amount, status)
select p.id, u.id, 'Extend loading dock', 12000, 'APPROVED'
from projects p cross join app_users u
where p.name = 'Lakeside Warehouse' and u.username = 'maria';

insert into change_orders (project_id, requested_by, description, amount, status)
select p.id, u.id, 'Add rooftop patio', 45000, 'REJECTED'
from projects p cross join app_users u
where p.name = 'Lakeside Warehouse' and u.username = 'maria';

-- Both orders were submitted by maria, then decided by dana.
insert into change_order_history (change_order_id, from_status, to_status, changed_by)
select id, 'DRAFT', 'SUBMITTED', requested_by from change_orders;

insert into change_order_history (change_order_id, from_status, to_status, changed_by)
select c.id, 'SUBMITTED', c.status, u.id
from change_orders c cross join app_users u
where u.username = 'dana';

commit;
exit
