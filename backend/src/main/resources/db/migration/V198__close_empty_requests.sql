-- T337: the page « Lancer un processus » made requests about nothing: a kind, and a number that belongs to no paper. The page is removed.
-- What it left still waits for somebody. It is closed with a reason; nothing is deleted. A request about a real paper is not touched.
with empty_one as (
  update process_instance i set status = 'CANCELLED', updated_at = now()
   where i.status = 'RUNNING' and i.subject_type in ('PAYMENT', 'PURCHASE', 'CONTRACT', 'RECEPTION', 'OTHER')
     and not exists (select 1 from cash_movement m where m.id = i.subject_id or m.process_instance_id = i.id)
     and not exists (select 1 from purchase_order o where o.id = i.subject_id)
     and not exists (select 1 from ticket t where t.id = i.subject_id)
     and not exists (select 1 from document d where d.id = i.subject_id)
     and not exists (select 1 from sub_contract c where c.id = i.subject_id)
     and not exists (select 1 from site_request r where r.id = i.subject_id)
  returning i.id, i.org_id
), step as (
  update process_step_instance s set status = 'SKIPPED', completed_at = now(),
         comment = 'Demande vide : elle ne parle d''aucun papier. HYDRA l''a fermée.'
    from empty_one e where s.instance_id = e.id and s.status = 'PENDING'
)
insert into event_log (org_id, user_id, action, entity_type, entity_id, details)
select org_id, null, 'PROCESS_CANCELLED', 'process_instance', id, '{"reason":"Demande vide, sans papier","why":"V198"}'::jsonb from empty_one;
