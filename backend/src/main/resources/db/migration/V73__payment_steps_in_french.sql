-- V73 — the payment approval steps seeded in English (V17, V39) are read by office staff every day.
-- Names only: step_key, order and role do not change. Waiting steps are renamed too; a name a company typed itself is kept.
update process_template set name = 'Approbation de paiement' where name = 'Payment Approval';

update process_template_step set name = case name
         when 'Create/confirm payment intent'          then 'Contrôler le dossier de paiement'
         when 'Approve/reject payment'                 then 'Approuver le paiement'
         when 'Marks completed (hook for caisse post)' then 'Confirmer le paiement fait'
       end
 where name in ('Create/confirm payment intent', 'Approve/reject payment', 'Marks completed (hook for caisse post)');

update process_step_instance set name = case name
         when 'Create/confirm payment intent'          then 'Contrôler le dossier de paiement'
         when 'Approve/reject payment'                 then 'Approuver le paiement'
         when 'Marks completed (hook for caisse post)' then 'Confirmer le paiement fait'
       end
 where name in ('Create/confirm payment intent', 'Approve/reject payment', 'Marks completed (hook for caisse post)');
