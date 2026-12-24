#!/bin/bash
# Creates the account the API logs in with. It gets only what it needs.
# This runs last: being able to log in means the database is ready.

if [[ ! "$BUILDLEDGER_DB_PASSWORD" =~ ^[A-Za-z][A-Za-z0-9]{7,29}$ ]]; then
  echo "BUILDLEDGER_DB_PASSWORD must be 8-30 letters and numbers, starting with a letter."
  exit 1
fi

sqlplus -s / as sysdba <<SQL
whenever sqlerror exit failure rollback
alter session set container = FREEPDB1;

create user buildledger_app identified by "$BUILDLEDGER_DB_PASSWORD";

grant select on buildledger_owner.app_users to buildledger_app;
grant select on buildledger_owner.projects to buildledger_app;
grant select on buildledger_owner.change_orders to buildledger_app;
grant select on buildledger_owner.change_order_history to buildledger_app;
grant select on buildledger_owner.project_budgets to buildledger_app;

-- Only these columns. The app can't set or change a status directly, so it
-- can't skip the approval rules.
grant insert (name, original_budget) on buildledger_owner.projects to buildledger_app;
grant insert (project_id, requested_by, description, amount)
  on buildledger_owner.change_orders to buildledger_app;
grant update (description, amount) on buildledger_owner.change_orders to buildledger_app;

-- The one way to change a status.
grant execute on buildledger_owner.change_order_workflow to buildledger_app;

grant create session to buildledger_app;
exit
SQL
