-- T144: V161 wrote this view again without its protection. It must read stock with the rules of the person who asks (V59): each company sees only its own rows.
alter view stock_balance_org set (security_invoker = true);
