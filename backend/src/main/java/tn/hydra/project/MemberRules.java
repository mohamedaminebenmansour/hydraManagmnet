package tn.hydra.project;

import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** D351: nobody enters a chantier alone or raises their own role on it, so nobody gives themselves an approval. The gérant may. */
final class MemberRules {

    /** From the least to the most. */
    private static final List<String> RANK = List.of("VIEWER", "ENGINEER", "MANAGER", "ADMIN");

    private MemberRules() {}

    /** before: the role on the chantier today, null for somebody who is not on it. */
    static void notOneself(AppUser me, UUID person, String before, String after) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || !me.getId().equals(person) || before != null && RANK.indexOf(after) <= RANK.indexOf(before)) return;
        throw new BusinessRuleException("NOT_ONESELF", "Vous ne pouvez pas vous ajouter ni augmenter votre propre rôle sur un chantier : demandez au gérant ou à un responsable du chantier.");
    }
}
