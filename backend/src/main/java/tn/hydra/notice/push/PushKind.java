package tn.hydra.notice.push;

/** PT3: what is told, a danger being an urgent message that never waits. The order is what matters first. Words: PT2, never a name, an amount or a chantier. */
enum PushKind {
    DANGER("Un danger est signalé. Écoutez-le maintenant.", "%d dangers sont signalés. Écoutez-les maintenant.", "/a-ecouter"),
    URGENT("Un message urgent attend.", "%d messages urgents attendent.", "/a-ecouter"),
    QUESTION("Une question vous attend.", "%d questions vous attendent.", "/a-ecouter"),
    PAYMENT("Un paiement attend votre décision.", "%d paiements attendent votre décision.", "/mes-actions"),
    TURN("C'est à vous : une demande ou un signalement vous attend.", "C'est à vous : %d choses vous attendent.", "/mes-actions"),
    ANSWER("Une réponse vous attend.", "%d réponses vous attendent.", "/a-ecouter"),
    REFUSED("Une de vos demandes a été refusée.", "%d de vos demandes ont été refusées.", "/"),
    REPLY("Votre demande a une réponse.", "%d de vos demandes ont une réponse.", "/");

    final String one, many, page;

    PushKind(String one, String many, String page) {
        this.one = one;
        this.many = many;
        this.page = page;
    }
}
