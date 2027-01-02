# Carte d'impact des tables (générée)

Générée par `python tools/impact/impact.py map`. **Ne pas modifier à la main.**
Méthode : `docs/core/CHANGE-IMPACT.md`.

⚠ = table écrite par plus d'un module métier : toute modification doit vérifier chaque module écrivain.
`config` n'écrit que les données de démarrage et de démo ; il n'est pas compté dans le risque.

| Table | Créée | Écrite par | Lue par | Risque |
|---|---|---|---|---|
| `answer_voice` | V142 | answer, voice | field, mobile, need, takeout, ticket, trial | ⚠ |
| `app_user` | V1 | auth, config, user | audit, cash, check, controle, dossier, event, evidence, field, guard, history, home, imports, letter, machine, market, mobile, modules, need, notice, opening, period, place, process, project, proof, purchase, quality, role, security, start, stock, subaccess, subcontract, takeout, tax, ticket, timeline, trial, voice | ⚠ |
| `article_test_need` | V119 | quality | — |  |
| `bank_check` | V209 | cash | — |  |
| `bank_import_profile` | V67 | cash | — |  |
| `bank_line` | V67 | cash | opening, period, process |  |
| `bank_line_part` | V79 | cash | process |  |
| `bank_statement` | V67 | cash | imports, opening, period, start |  |
| `bon_livraison` | V33 | field, purchase | article, cash, dossier, find, letter, mobile, need, period, place, project, stock, subcontract, trial | ⚠ |
| `bon_livraison_line` | V33 | purchase | article, dossier, field, letter, need, place, stock, subcontract |  |
| `bon_livraison_share` | V160 | purchase | — |  |
| `bordereau_line` | V37 | config, project | article, cash, field, market, place, proof, quality, stock, subcontract, timeline |  |
| `bordereau_version` | V37 | project | article, cash, config, cost, field, market, place, quality, stock, subcontract |  |
| `cash_batch` | V88 | cash | field |  |
| `cash_batch_document` | V88 | cash | — |  |
| `cash_batch_line` | V88 | cash | field |  |
| `cash_count` | V71 | cash | field, process, project, start |  |
| `cash_forecast_item` | V86 | cash, config | — |  |
| `cash_gap` | V71 | cash | field, opening, period, process |  |
| `cash_movement` | V20 | cash, config | check, cost, dossier, evidence, field, find, home, machine, market, mobile, need, opening, period, process, project, purchase, subcontract, withholding |  |
| `cash_movement_document` | V20 | cash | dossier, subcontract |  |
| `cash_operation_key` | V80 | cash | — |  |
| `cash_pot` | V20 | cash, config, project | field, home, imports, mobile, need, opening, period, process, purchase, start, timeline, trial | ⚠ |
| `change_log` | V61 | — | dossier, history, timeline |  |
| `check_decision` | V95 | check | — |  |
| `check_month` | V98 | check | — |  |
| `check_setting` | V95 | check | dossier |  |
| `company_list_item` | V119 | guard | field, market, quality, stock |  |
| `company_profile` | V54 | cash, organization, process, purchase | config, field, letter, market, place, start, subcontract, takeout | ⚠ |
| `company_start_mark` | V154 | start | auth |  |
| `control_pass` | V119 | guard | dossier, process, purchase |  |
| `control_rule` | V119 | guard | dossier |  |
| `cost_key` | V75 | cost, purchase | cash | ⚠ |
| `crew_setting` | V182 | field | — |  |
| `crew_week_check` | V183 | field | — |  |
| `ctl_account` | V55 | controle | — |  |
| `ctl_article_alias` | V56 | controle | — |  |
| `ctl_import` | V55 | controle | — |  |
| `ctl_justification` | V55 | controle | — |  |
| `ctl_line` | V55 | controle | — |  |
| `ctl_recap` | V57 | controle | — |  |
| `ctl_st_account` | V55 | controle | — |  |
| `ctl_st_line` | V55 | controle | — |  |
| `ctl_validation` | V55 | controle | — |  |
| `data_takeout` | V180 | takeout | — |  |
| `dated_paper` | V188 | letter | cash |  |
| `delivery_problem` | V223 | mobile | field |  |
| `delivery_setting` | V223 | field | — |  |
| `delivery_surplus` | V205 | purchase | — |  |
| `doc_folder` | V8 | cash, config, document, project, stock | find, market, process, purchase, security, takeout, timeline | ⚠ |
| `doc_folder_template` | V8 | — | config, document, project, security |  |
| `doc_number_series` | V65 | letter | — |  |
| `document` | V10 | config | cash, document, dossier, find, letter, market, process, project, purchase, security, stock, subcontract, takeout, ticket, user |  |
| `document_revision` | V10 | — | cash, document, dossier, field, letter, market, mobile, place, process, project, proof, subcontract, takeout, ticket |  |
| `document_tag` | V10 | — | — | orpheline |
| `domain_event` | V47 | event | — |  |
| `event_log` | V1 | audit | cash, period, process, user |  |
| `extra_work` | V134 | market | — |  |
| `extra_work_file` | V134 | market | — |  |
| `extra_work_setting` | V134 | market | — |  |
| `facture` | V34 | field, purchase, subcontract | cash, check, cost, dossier, evidence, find, machine, mobile, period, withholding | ⚠ |
| `facture_line` | V34 | purchase | cost, stock |  |
| `facture_situation` | V148 | subcontract | cash, dossier |  |
| `facture_tax` | V114 | purchase | withholding |  |
| `final_cost_word` | V241 | cash | — |  |
| `folder_access` | V15 | security | — |  |
| `folder_access_default` | V131 | security | — |  |
| `fuel_exit` | V251 | stock | subcontract |  |
| `fuel_paper` | V251 | field | — |  |
| `fuel_word` | V179 | machine | — |  |
| `groupement` | V54 | organization | config, market |  |
| `groupement_member` | V54 | organization | — |  |
| `holder_act` | V161 | stock | — |  |
| `incompatible_role_pair` | V1 | — | security |  |
| `item_alias` | V30 | imports, stock | — | ⚠ |
| `item_code_counter` | V145 | stock | — |  |
| `item_family` | V145 | stock | machine, purchase, timeline |  |
| `item_need` | V121 | purchase | article, stock |  |
| `item_old_code` | V145 | stock | — |  |
| `item_trait` | V145 | stock | — |  |
| `known_device` | V133 | auth | — |  |
| `let_file` | V123 | letter | dossier |  |
| `let_letter` | V123 | letter | dossier, find, market |  |
| `let_model` | V123 | letter | — |  |
| `let_setting` | V123 | letter | — |  |
| `lin_check` | V233 | place | — |  |
| `lin_check_article` | V233 | place | — |  |
| `lin_ground` | V219 | place | — |  |
| `lin_line` | V191 | place | config, field, ticket |  |
| `lin_measure` | V191 | field | place |  |
| `lin_point` | V191 | place | field |  |
| `lin_rock_mark` | V227 | place | common |  |
| `lin_rock_paper` | V234 | place | — |  |
| `lin_rock_price` | V234 | place | — |  |
| `lin_seen` | V191 | place | common, field |  |
| `lin_special` | V193 | place | config |  |
| `lin_special_need` | V193 | place | — |  |
| `lin_trench_setting` | V232 | place | — |  |
| `list_import` | V254 | imports | — |  |
| `list_import_line` | V254 | imports | — |  |
| `machine_breakdown` | V164 | machine | field, timeline, warning |  |
| `machine_paper` | V164 | machine, purchase | — | ⚠ |
| `material_approval` | V187 | purchase | market |  |
| `mkt_bill_step` | V107 | market | dossier, process |  |
| `mkt_caution` | V110 | market | letter |  |
| `mkt_claim` | V124 | market | letter |  |
| `mkt_claim_setting` | V124 | market | — |  |
| `mkt_contract_card` | V122 | market | config, subcontract |  |
| `mkt_decompte` | V91 | market | dossier, evidence, letter, opening, place, process, project, proof, start, tax |  |
| `mkt_decompte_line` | V91 | market | proof |  |
| `mkt_delay_setting` | V122 | market | — |  |
| `mkt_expected_date` | V110 | market | — |  |
| `mkt_interest_rate` | V124 | market | — |  |
| `mkt_market` | V91 | market | cash, config, dossier, evidence, find, letter, opening, place, process, project, proof, start, subcontract, tax |  |
| `mkt_receipt_place` | V107 | market | — |  |
| `mkt_retention_back` | V110 | market | — |  |
| `mkt_service_order` | V122 | market | letter |  |
| `mkt_signed` | V119 | market | dossier, evidence |  |
| `mkt_signed_line` | V119 | market | — |  |
| `mkt_stop` | V122 | market | field, letter, subcontract |  |
| `mkt_stop_cause` | V122 | market | field, letter |  |
| `mkt_stop_file` | V122 | market | — |  |
| `mobile_phone` | V136 | auth | — |  |
| `mobile_phone_state` | V230 | auth | — |  |
| `mobile_setting` | V136 | auth | — |  |
| `module_part` | V235 | — | guard, modules, process |  |
| `money_alert_setting` | V83 | cash | — |  |
| `money_alert_snooze` | V83 | cash | — |  |
| `money_request` | V138 | cash | mobile, need, notice, process |  |
| `month_compare` | V163 | period | — |  |
| `notice_reader` | V104 | notice | — |  |
| `notice_refusal` | V103 | notice | — |  |
| `notice_sent` | V103 | notice | — |  |
| `notice_setting` | V103 | notice | — |  |
| `number_format` | V121 | common | — |  |
| `org_module` | V235 | modules | guard, process |  |
| `organization` | V1 | config, security | cash, dossier, field, letter, market, organization, place, purchase, subaccess, subcontract, takeout, tax, trial, user, voice, withholding |  |
| `ouvrage` | V36 | project | config, place, ticket |  |
| `paper_proof` | V195 | proof | dossier, subcontract |  |
| `party` | V20 | cash, config, withholding | article, check, cost, dossier, field, find, imports, letter, machine, market, mobile, need, opening, period, place, process, proof, purchase, start, stock, subaccess, subcontract, tax, ticket, timeline, trial, voice | ⚠ |
| `party_rib` | V72 | cash | process |  |
| `password_token` | V52 | auth, security | — | ⚠ |
| `payment_allocation` | V70 | cash, purchase | check, dossier, period, subcontract, withholding | ⚠ |
| `payment_mode_def` | V77 | cash | — |  |
| `payment_reason` | V101 | cash | — |  |
| `payment_voucher` | V77 | cash | dossier, subcontract |  |
| `payment_voucher_setting` | V77 | cash | — |  |
| `payment_withholding` | V116 | cash, purchase, withholding | — | ⚠ |
| `pce_piece` | V192 | place | ticket |  |
| `pce_plan` | V192 | place | ticket |  |
| `pce_step` | V192 | place | common |  |
| `period_close` | V65 | period | check |  |
| `permission` | V1 | — | role, security |  |
| `phone_code` | V143 | auth | — |  |
| `place_setting` | V190 | place | — |  |
| `plc_problem` | V193 | ticket | place |  |
| `press_key` | V247 | common | — |  |
| `price_request` | V144 | purchase | — |  |
| `price_request_line` | V144 | purchase | stock |  |
| `process_instance` | V17 | cash, config, process, purchase | check, dossier, market, mobile, need, notice, period, project, subcontract, withholding | ⚠ |
| `process_step_approval` | V40 | process | check, dossier, mobile |  |
| `process_step_document` | V17 | process | — |  |
| `process_step_instance` | V17 | process, purchase | cash, check, config, dossier, mobile, need, notice, period | ⚠ |
| `process_template` | V17 | cash, process | config, dossier, project | ⚠ |
| `process_template_step` | V17 | cash, process | dossier, need, project | ⚠ |
| `process_version` | V128 | — | process |  |
| `process_version_step` | V128 | — | cash, process |  |
| `project` | V5 | config, place, project | article, auth, cash, check, common, cost, document, dossier, draft, event, field, find, guard, home, imports, letter, machine, market, mobile, need, opening, organization, period, process, purchase, quality, security, start, stock, subaccess, subcontract, takeout, tax, ticket, timeline, trial, user, voice, warning, withholding | ⚠ |
| `project_article` | V105 | project | article, market, mobile, need, place, purchase, quality, stock, subcontract |  |
| `project_member` | V8 | auth, config, project | document, field, mobile, process, role, security, ticket, user, voice | ⚠ |
| `project_process_template` | V18 | process | dossier |  |
| `project_role_assignee` | V27 | process | — |  |
| `project_start_skip` | V108 | project | — |  |
| `purchase_order` | V32 | purchase | cash, config, cost, dossier, field, find, letter, mobile, need, notice, period, process, project, subcontract, warning |  |
| `purchase_order_line` | V32 | — | config, cost, field, letter, mobile, need, purchase, stock, subcontract, warning |  |
| `purchase_tax` | V114 | purchase | cash, withholding |  |
| `purchase_tax_value` | V114 | purchase | — |  |
| `push_device` | V171 | notice, security | — | ⚠ |
| `quality_test` | V119 | quality | field, market |  |
| `role` | V1 | config, role | auth, dossier, need, process, project, security, start, ticket, timeline, user |  |
| `role_permission` | V1 | config, role | cash, field, process, project, security, subcontract |  |
| `second_step` | V133 | auth | — |  |
| `second_step_code` | V133 | auth | — |  |
| `second_step_setting` | V133 | auth | — |  |
| `site_condition` | V127 | field | — |  |
| `site_day` | V126 | field | article, machine, mobile, place, subcontract, trial, warning |  |
| `site_day_close` | V222 | mobile | field, place |  |
| `site_day_condition` | V127 | field | — |  |
| `site_day_line` | V126 | field | article, machine, mobile, place, subaccess, subcontract, warning |  |
| `site_day_phone` | V138 | mobile | — |  |
| `site_day_worker` | V182 | field | — |  |
| `site_entry` | V76 | field, purchase | article, cash, config, dossier, draft, home, mobile, notice, period, place, process, project, proof, subcontract, ticket, trial | ⚠ |
| `site_media` | V76 | field | cash, dossier, home, mobile, place, proof, subcontract, ticket |  |
| `site_meeting` | V185 | field | — |  |
| `site_meeting_decision` | V185 | field | — |  |
| `site_message` | V166 | voice | dossier, notice, period, place, process, subcontract, timeline, trial |  |
| `site_message_link` | V166 | voice | dossier, subcontract |  |
| `site_message_part` | V166 | voice | dossier, mobile, notice, takeout |  |
| `site_message_phone` | V169 | voice | mobile, notice |  |
| `site_problem` | V137 | mobile | ticket |  |
| `site_problem_media` | V137 | mobile | ticket |  |
| `site_report_setting` | V231 | report | — |  |
| `site_request` | V153 | need | dossier, field, mobile, notice, process, project, subcontract, timeline, trial, voice |  |
| `site_request_act` | V153 | need | dossier, notice, subcontract, trial |  |
| `site_request_photo` | V153 | need | dossier, mobile |  |
| `site_resource` | V126 | field, machine | article, config, mobile, need, place, subaccess, subcontract, timeline, warning | ⚠ |
| `site_resource_rate` | V126 | field | — |  |
| `site_team` | V151 | field | config, mobile, timeline |  |
| `site_team_line` | V151 | field | — |  |
| `site_test` | V135 | quality | — |  |
| `site_test_file` | V135 | quality | — |  |
| `site_test_measure` | V135 | quality | — |  |
| `site_test_rule` | V135 | quality | — |  |
| `site_test_setting` | V135 | quality | — |  |
| `site_test_value` | V135 | quality | — |  |
| `site_week_task` | V184 | field | — |  |
| `site_worker` | V182 | field | — |  |
| `site_worker_name` | V182 | field | timeline |  |
| `sound_heard` | V172 | voice | — |  |
| `spring_session` | V60 | security | — |  |
| `spring_session_attributes` | V60 | — | — | orpheline |
| `starting_check` | V130 | opening | — |  |
| `stock_exit` | V129 | stock | article, mobile, place, subcontract |  |
| `stock_exit_line` | V129 | stock | article, mobile, need, place, subcontract |  |
| `stock_exit_photo` | V129 | stock | subcontract |  |
| `stock_item` | V30 | imports, stock | article, config, dossier, field, find, letter, machine, market, mobile, need, place, purchase, subcontract, timeline, warning | ⚠ |
| `stock_location` | V30 | stock | dossier, field, need, place, purchase, subcontract, warning |  |
| `stock_move` | V30 | — | article, dossier, imports, machine, mobile, need, place, purchase, stock, subcontract, warning |  |
| `stock_move_document` | V31 | stock | subcontract |  |
| `sub_advance_word` | V158 | subcontract | — |  |
| `sub_amendment` | V89 | subcontract | — |  |
| `sub_amendment_line` | V89 | subcontract | article, cash, stock |  |
| `sub_attachment` | V87 | subcontract | article, cash, dossier, opening, period, place, process, project, proof, purchase, start, stock, tax |  |
| `sub_attachment_line` | V87 | subcontract | article, cash, process, purchase, stock, tax |  |
| `sub_charge` | V87 | subcontract | — |  |
| `sub_code` | V238 | subaccess | — |  |
| `sub_contract` | V87 | subcontract | article, cash, config, dossier, field, find, letter, machine, market, mobile, need, opening, period, place, process, project, proof, purchase, start, stock, subaccess, tax, voice |  |
| `sub_contract_check` | V120 | subcontract | dossier |  |
| `sub_contract_clause` | V120 | subcontract | — |  |
| `sub_contract_fact` | V173 | subcontract | — |  |
| `sub_contract_line` | V87 | subcontract | article, cash, config, field, place, process, proof, purchase, stock, tax |  |
| `sub_contract_text` | V178 | subcontract | — |  |
| `sub_day_added` | V173 | subcontract | — |  |
| `sub_dispute` | V162 | subcontract | cash |  |
| `sub_door` | V238 | config, subaccess | — |  |
| `sub_guarantee` | V156 | subcontract | cash, letter |  |
| `sub_model` | V178 | subcontract | — |  |
| `sub_model_version` | V178 | subcontract | — |  |
| `sub_person` | V238 | subaccess | config, subcontract |  |
| `sub_phone` | V238 | subaccess | — |  |
| `sub_proposal` | V239 | config, mobile, subaccess | — | ⚠ |
| `sub_proposal_line` | V239 | config, subaccess | — |  |
| `sub_retention_ask` | V250 | subcontract | process |  |
| `sub_statement_answer` | V162 | subcontract | cash |  |
| `sub_supply_term` | V155 | subcontract | — |  |
| `sub_text_setting` | V178 | subcontract | — |  |
| `sub_wage_word` | V156 | subcontract | cash |  |
| `supplier_item_name` | V144 | purchase | stock |  |
| `supplier_quote` | V144 | purchase | — |  |
| `supplier_quote_line` | V144 | purchase | stock |  |
| `support_access` | V180 | auth | — |  |
| `support_view` | V180 | auth | — |  |
| `tag` | V10 | — | document |  |
| `tax_calendar_item` | V86 | cash | withholding |  |
| `tax_rate` | V109 | tax | — |  |
| `tax_rate_use` | V109 | tax | — |  |
| `ticket` | V1 | config, process, ticket | cash, field, market, mobile, notice, place, project, user, voice | ⚠ |
| `ticket_attachment` | V49 | mobile, ticket | — | ⚠ |
| `ticket_comment` | V50 | ticket | config, mobile, notice, process |  |
| `ticket_heard` | V194 | ticket | — |  |
| `ticket_spot` | V190 | ticket | — |  |
| `ticket_told` | V223 | mobile | field, process, ticket |  |
| `toxic_pair_override` | V1 | user | — |  |
| `trial_setting` | V175 | trial | — |  |
| `trouble` | V175 | trial | — |  |
| `user_role` | V1 | auth, config, user | cash, field, process, project, role, security, start, subcontract, ticket | ⚠ |
| `voice_phone` | V168 | voice | — |  |
| `voice_setting` | V166 | voice | need, trial |  |
| `warning_word` | V240 | warning | guard |  |
| `withholding_certificate` | V116 | market, withholding | timeline | ⚠ |
| `withholding_settlement` | V116 | withholding | cash |  |
| `wrk_step` | V226 | place | common |  |
