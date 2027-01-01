-- T419: the office accepts a stretch « from here to there », and the site had said another place (WorkStretches.move). V191 took « update » away from the whole table, so the server of the company,
-- which runs as hydra_app, refused every accepted stretch. Only the two ends may move; the article, the quantity and the decision stay in site_entry. No row changes.
grant update (from_pk, to_pk) on lin_measure to hydra_app;
