package tn.hydra.notice.push;

/** PT3: the five things, a danger being an urgent message that never waits. The order is what matters first. Words: PT2, never a name, an amount or a chantier. */
enum PushKind {
    DANGER("Un danger est signalé. Écoutez-le maintenant.", "%d dangers sont signalés. Écoutez-les maintenant.", "/a-ecouter"),
    URGENT("Un message urgent attend.", "%d messages urgents attendent.", "/a-ecouter"),
    QUESTION("Une question vous attend.", "%d questions vous attendent.", "/a-ecouter"),
    PAYMENT("Un paiement attend votre décision.", "%d paiements attendent votre décision.", "/mes-actions"),
    ANSWER("Une réponse vous attend.", "%d réponses vous attendent.", "/a-ecouter"),
    REFUSED("Une de vos demandes a été refusée.", "%d de vos demandes ont été refusées.", "/");

    final String one, many, page;

    PushKind(String one, String many, String page) {
        this.one = one;
        this.many = many;
        this.page = page;
    }
}
