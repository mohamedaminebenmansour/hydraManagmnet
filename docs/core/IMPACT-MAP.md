# Carte d'impact des tables (générée)

Générée par `python tools/impact/impact.py map`. **Ne pas modifier à la main.**
Méthode : `docs/core/CHANGE-IMPACT.md`.

⚠ = table écrite par plus d'un module métier : toute modification doit vérifier chaque module écrivain.
`config` n'écrit que les données de démarrage et de démo ; il n'est pas compté dans le risque.

| Table | Créée | Écrite par | Lue par | Risque |
|---|---|---|---|---|
| `app_user` | V1 | auth, config, user | audit, cash, check, controle, event, field, history, letter, market, notice, period, process, project, purchase, role, security, stock, subcontract, tax, ticket, timeline | ⚠ |
| `bank_import_profile` | V67 | cash | — |  |
| `bank_line` | V67 | cash | period, process |  |
| `bank_line_part` | V79 | cash | process |  |
| `bank_statement` | V67 | cash | period |  |
| `bon_livraison` | V33 | — | cash, field, purchase |  |
| `bon_livraison_line` | V33 | purchase | field |  |
| `bordereau_line` | V37 | config, project | market, subcontract |  |
| `bordereau_version` | V37 | project | config, cost, market, subcontract |  |
| `cash_batch` | V88 | cash | field |  |
| `cash_batch_document` | V88 | cash | — |  |
| `cash_batch_line` | V88 | cash | field |  |
| `cash_count` | V71 | cash | field, process |  |
| `cash_forecast_item` | V86 | cash, config | — |  |
| `cash_gap` | V71 | cash | field, period, process |  |
| `cash_movement` | V20 | cash, config | check, cost, field, home, market, period, process, purchase, subcontract |  |
| `cash_movement_document` | V20 | cash | — |  |
| `cash_operation_key` | V80 | cash | — |  |
| `cash_pot` | V20 | cash, config | field, home, period, process, project, purchase, timeline |  |
| `change_log` | V61 | — | history, timeline |  |
| `check_decision` | V95 | check | — |  |
| `check_month` | V98 | check | — |  |
| `check_setting` | V95 | check | — |  |
| `company_profile` | V54 | cash, organization, purchase | config, field, letter, market, subcontract | ⚠ |
| `cost_key` | V75 | cost | cash |  |
| `ctl_account` | V55 | controle | — |  |
| `ctl_article_alias` | V56 | controle | — |  |
| `ctl_import` | V55 | controle | — |  |
| `ctl_justification` | V55 | controle | — |  |
| `ctl_line` | V55 | controle | — |  |
| `ctl_recap` | V57 | controle | — |  |
| `ctl_st_account` | V55 | controle | — |  |
| `ctl_st_line` | V55 | controle | — |  |
| `ctl_validation` | V55 | controle | — |  |
| `doc_folder` | V8 | cash, config, document, project, stock | purchase, security, timeline | ⚠ |
| `doc_folder_template` | V8 | — | config, document, project |  |
| `doc_number_series` | V65 | letter | — |  |
| `document` | V10 | config | cash, document, letter, market, process, project, purchase, stock, ticket, user |  |
| `document_revision` | V10 | — | cash, document, field, letter, market, process, project, ticket |  |
| `document_tag` | V10 | — | — | orpheline |
| `domain_event` | V47 | event | — |  |
| `event_log` | V1 | audit | cash, period, user |  |
| `facture` | V34 | purchase | cash, check, cost, period |  |
| `facture_line` | V34 | — | cost, purchase |  |
| `facture_tax` | V114 | purchase | — |  |
| `folder_access` | V15 | security | — |  |
| `groupement` | V54 | organization | config |  |
| `groupement_member` | V54 | organization | — |  |
| `incompatible_role_pair` | V1 | — | security |  |
| `item_alias` | V30 | — | imports, stock |  |
| `let_file` | V123 | letter | — |  |
| `let_letter` | V123 | letter | market |  |
| `let_model` | V123 | letter | — |  |
| `let_setting` | V123 | letter | — |  |
| `mkt_bill_step` | V107 | market | — |  |
| `mkt_caution` | V110 | market | — |  |
| `mkt_claim` | V124 | market | letter |  |
| `mkt_claim_setting` | V124 | market | — |  |
| `mkt_contract_card` | V122 | market | config |  |
| `mkt_decompte` | V91 | market | project, tax |  |
| `mkt_decompte_line` | V91 | market | — |  |
| `mkt_delay_setting` | V122 | market | — |  |
| `mkt_expected_date` | V110 | market | — |  |
| `mkt_interest_rate` | V124 | market | — |  |
| `mkt_market` | V91 | market | config, letter, project, tax |  |
| `mkt_receipt_place` | V107 | market | — |  |
| `mkt_retention_back` | V110 | market | — |  |
| `mkt_service_order` | V122 | market | letter |  |
| `mkt_stop` | V122 | market | letter |  |
| `mkt_stop_cause` | V122 | market | letter |  |
| `mkt_stop_file` | V122 | market | — |  |
| `money_alert_setting` | V83 | cash | — |  |
| `money_alert_snooze` | V83 | cash | — |  |
| `notice_reader` | V104 | notice | — |  |
| `notice_refusal` | V103 | notice | — |  |
| `notice_sent` | V103 | notice | — |  |
| `notice_setting` | V103 | notice | — |  |
| `organization` | V1 | config | cash, letter, organization, purchase, subcontract, tax, user |  |
| `ouvrage` | V36 | project | ticket |  |
| `party` | V20 | cash, config | check, cost, field, letter, market, period, process, purchase, subcontract, tax, ticket |  |
| `party_rib` | V72 | cash | process |  |
| `password_token` | V52 | auth | — |  |
| `payment_allocation` | V70 | cash | check, cost, period |  |
| `payment_mode_def` | V77 | cash | — |  |
| `payment_reason` | V101 | cash | — |  |
| `payment_voucher` | V77 | cash | — |  |
| `payment_voucher_setting` | V77 | cash | — |  |
| `period_close` | V65 | period | check |  |
| `permission` | V1 | — | role, security |  |
| `process_instance` | V17 | config, process, purchase | cash, check, market, period, subcontract | ⚠ |
| `process_step_approval` | V40 | process | check |  |
| `process_step_document` | V17 | process | — |  |
| `process_step_instance` | V17 | process, purchase | cash, check, config, period | ⚠ |
| `process_template` | V17 | process | config, project |  |
| `process_template_step` | V17 | process | cash, project |  |
| `project` | V5 | config, project | cash, check, cost, document, event, field, home, letter, market, organization, period, process, purchase, security, stock, subcontract, tax, ticket, timeline, user |  |
| `project_article` | V105 | project | subcontract |  |
| `project_member` | V8 | config, project | document, field, process, security, ticket, user |  |
| `project_process_template` | V18 | process | project |  |
| `project_role_assignee` | V27 | process | project |  |
| `project_start_skip` | V108 | project | — |  |
| `purchase_order` | V32 | purchase | cash, cost, field, period, process, subcontract |  |
| `purchase_order_line` | V32 | — | cost, field, process, purchase, subcontract |  |
| `purchase_tax` | V114 | purchase | — |  |
| `purchase_tax_value` | V114 | purchase | — |  |
| `role` | V1 | config, role | process, project, security, ticket, timeline, user |  |
| `role_permission` | V1 | config, role | cash, field, process, project, security |  |
| `site_entry` | V76 | field | cash, period, process |  |
| `site_media` | V76 | field | cash |  |
| `spring_session` | V60 | security | — |  |
| `spring_session_attributes` | V60 | — | — | orpheline |
| `stock_item` | V30 | — | field, imports, purchase, stock, subcontract, timeline |  |
| `stock_location` | V30 | — | field, purchase, stock |  |
| `stock_move` | V30 | — | stock, subcontract |  |
| `stock_move_document` | V31 | stock | — |  |
| `sub_amendment` | V89 | subcontract | — |  |
| `sub_amendment_line` | V89 | subcontract | — |  |
| `sub_attachment` | V87 | subcontract | project, tax |  |
| `sub_attachment_line` | V87 | subcontract | tax |  |
| `sub_charge` | V87 | subcontract | — |  |
| `sub_contract` | V87 | subcontract | project, tax |  |
| `sub_contract_line` | V87 | subcontract | tax |  |
| `tag` | V10 | — | document |  |
| `tax_calendar_item` | V86 | cash | — |  |
| `tax_rate` | V109 | tax | — |  |
| `tax_rate_use` | V109 | tax | — |  |
| `ticket` | V1 | config, process, ticket | cash, user | ⚠ |
| `ticket_attachment` | V49 | ticket | — |  |
| `ticket_comment` | V50 | ticket | config |  |
| `toxic_pair_override` | V1 | user | — |  |
| `user_role` | V1 | config, user | cash, field, process, project, role, security, ticket |  |
