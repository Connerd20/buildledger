-- The only code allowed to edit a change order or change its status.
-- It runs with the owner's permissions, so the app can call it without being
-- able to change those things itself.
--
-- Nothing here commits. The caller commits, or rolls back to undo everything.
--
-- Errors:
--   -20001  change order not found
--   -20002  user not found
--   -20003  not possible from the current status
--   -20004  it's this person's own order
--   -20005  the amount is above this person's limit
--   -20006  it's someone else's draft
whenever sqlerror exit failure rollback
alter session set container = FREEPDB1;
alter session set current_schema = buildledger_owner;

create or replace package change_order_workflow as

  procedure edit_draft(
    p_order_id    in number,
    p_username    in varchar2,
    p_description in varchar2,
    p_amount      in number
  );

  procedure submit(p_order_id in number, p_username in varchar2);

  procedure approve(p_order_id in number, p_username in varchar2);

  procedure reject(p_order_id in number, p_username in varchar2);

end change_order_workflow;
/

create or replace package body change_order_workflow as

  c_project_manager_limit constant number := 10000;

  -- "for update" locks the row. If two people act on the same order at once,
  -- the second waits here, then sees the status the first one left behind.
  function lock_order(p_order_id in number) return change_orders%rowtype is
    l_order change_orders%rowtype;
  begin
    select * into l_order from change_orders where id = p_order_id for update;
    return l_order;
  exception
    when no_data_found then
      raise_application_error(-20001, 'Change order not found');
  end lock_order;

  function find_user(p_username in varchar2) return app_users%rowtype is
    l_user app_users%rowtype;
  begin
    select * into l_user from app_users where username = p_username;
    return l_user;
  exception
    when no_data_found then
      raise_application_error(-20002, 'User not found');
  end find_user;

  procedure require_status(p_order in change_orders%rowtype, p_status in varchar2) is
  begin
    if p_order.status <> p_status then
      raise_application_error(-20003,
        'Change order is ' || p_order.status || ', but must be ' || p_status);
    end if;
  end require_status;

  -- Otherwise someone could rewrite a colleague's draft and then approve it.
  procedure require_own_order(p_order in change_orders%rowtype, p_user in app_users%rowtype) is
  begin
    if p_order.requested_by <> p_user.id then
      raise_application_error(-20006, 'Only the requester can edit or submit a change order');
    end if;
  end require_own_order;

  procedure forbid_own_order(p_order in change_orders%rowtype, p_user in app_users%rowtype) is
  begin
    if p_order.requested_by = p_user.id then
      raise_application_error(-20004, 'You cannot decide your own change order');
    end if;
  end forbid_own_order;

  -- abs() ignores the minus sign, so a 50,000 credit counts as 50,000.
  procedure require_limit(p_order in change_orders%rowtype, p_user in app_users%rowtype) is
  begin
    if p_user.role <> 'DIRECTOR' and abs(p_order.amount) > c_project_manager_limit then
      raise_application_error(-20005, 'Amount is above your approval limit');
    end if;
  end require_limit;

  procedure change_status(
    p_order in change_orders%rowtype,
    p_user in app_users%rowtype,
    p_new_status in varchar2
  ) is
  begin
    update change_orders set status = p_new_status where id = p_order.id;

    insert into change_order_history (change_order_id, from_status, to_status, changed_by)
    values (p_order.id, p_order.status, p_new_status, p_user.id);
  end change_status;

  procedure edit_draft(
    p_order_id    in number,
    p_username    in varchar2,
    p_description in varchar2,
    p_amount      in number
  ) is
    l_user  app_users%rowtype := find_user(p_username);
    l_order change_orders%rowtype := lock_order(p_order_id);
  begin
    require_status(l_order, 'DRAFT');
    require_own_order(l_order, l_user);

    update change_orders
    set description = p_description, amount = p_amount
    where id = l_order.id;
  end edit_draft;

  procedure submit(p_order_id in number, p_username in varchar2) is
    l_user  app_users%rowtype := find_user(p_username);
    l_order change_orders%rowtype := lock_order(p_order_id);
  begin
    require_status(l_order, 'DRAFT');
    require_own_order(l_order, l_user);
    change_status(l_order, l_user, 'SUBMITTED');
  end submit;

  procedure approve(p_order_id in number, p_username in varchar2) is
    l_user  app_users%rowtype := find_user(p_username);
    l_order change_orders%rowtype := lock_order(p_order_id);
  begin
    require_status(l_order, 'SUBMITTED');
    forbid_own_order(l_order, l_user);
    require_limit(l_order, l_user);
    change_status(l_order, l_user, 'APPROVED');
  end approve;

  procedure reject(p_order_id in number, p_username in varchar2) is
    l_user  app_users%rowtype := find_user(p_username);
    l_order change_orders%rowtype := lock_order(p_order_id);
  begin
    require_status(l_order, 'SUBMITTED');
    forbid_own_order(l_order, l_user);
    change_status(l_order, l_user, 'REJECTED');
  end reject;

end change_order_workflow;
/

-- Oracle saves a package even when it has mistakes, so stop setup if it does.
declare
  l_errors number;
begin
  select count(*) into l_errors from dba_errors where owner = 'BUILDLEDGER_OWNER';
  if l_errors > 0 then
    raise_application_error(-20000, 'The approval package did not compile');
  end if;
end;
/

exit
