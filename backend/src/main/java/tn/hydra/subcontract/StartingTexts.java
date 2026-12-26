package tn.hydra.subcontract;

import java.util.List;

/**
 * T179 (CM7): the four starting texts of HYDRA. Short sentences, no article of law, no figure: every figure is a place that HYDRA fills.
 * « à faire lire par votre avocat » stays on them until a person says that the lawyer read them.
 */
final class StartingTexts {

    record Text(String code, String label, String title, String body, String titleAr, String bodyAr) {}

    private static final String TITLE = "Contrat de sous-traitance n° {contrat}", TITLE_AR = "عقد مناولة عدد {contrat}";

    private static final String WHO = """
            Entre {société}, matricule fiscal {matricule société}, {adresse société}, ci-après « l'entreprise »,
            et {sous-traitant}, matricule fiscal {matricule sous-traitant}, {adresse sous-traitant}, ci-après « le sous-traitant ».

            Ces travaux font partie du marché {marché}, que l'entreprise a conclu avec son client.

            Article {n}. Objet
            Le sous-traitant exécute : {objet}, sur le chantier « {chantier} ». %s

            Article {n}. Qui apporte quoi
            {qui apporte quoi}

            Article {n}. Prix
            Les quantités sont prévues : seul le travail mesuré et accepté est payé.
            {tableau des prix}
            Montant du contrat, TVA de {taux de tva} comprise : {montant} ({montant en lettres}).

            Article {n}. Début
            Les travaux commencent {début}.

            Article {n}. Délai
            Le sous-traitant termine en {durée}.

            Ne comptent pas dans ce délai : {jours non comptés}.

            Article {n}. Retard du sous-traitant
            S'il termine après son délai, le sous-traitant doit {retard}.

            Cette somme ne dépasse pas {plafond du retard}.
            """;

    private static final String BRINGS = """

            Article {n}. Demander le matériel
            Le sous-traitant demande par écrit ce que l'entreprise doit apporter, au moins {préavis} avant d'en avoir besoin.
            """;

    private static final String OUR_LATE = """

            Article {n}. Retard de l'entreprise
            Si l'entreprise apporte en retard ce qu'elle doit apporter, {notre retard}.
            """;

    private static final String LOSSES = """

            Article {n}. Pertes de matériel
            Les pertes et les chutes acceptées sont de {pertes}. Le matériel qui manque au-delà est à expliquer.
            """;

    private static final String END = """

            Article {n}. Mesure
            Le travail est mesuré par {qui mesure}.

            L'attachement est accepté par {qui accepte}.

            Article {n}. Paiement
            Le sous-traitant est payé {paiement}.

            Avec chaque demande de paiement, il donne : {papiers}.

            Article {n}. Avance
            Une avance peut être donnée, jusqu'à {avance} du montant du contrat. Elle est reprise sur les situations suivantes.

            Article {n}. Retenue de garantie
            L'entreprise garde {retenue} de chaque situation. Elle rend cette somme après la réception définitive, ou contre une caution bancaire.

            Article {n}. Garantie
            Le sous-traitant donne une garantie de {garantie}.

            Article {n}. Changements
            Un changement des travaux, des prix ou du délai est écrit et signé par les deux parties, dans un avenant.""";

    private static final String WHO_AR = """
            بين {société}، المعرف الجبائي {matricule société}، {adresse société}، المشار إليها فيما يلي بـ«المقاولة»،
            و{sous-traitant}، المعرف الجبائي {matricule sous-traitant}، {adresse sous-traitant}، المشار إليه فيما يلي بـ«المناول».

            هذه الأشغال جزء من الصفقة {marché} التي أبرمتها المقاولة مع حريفها.

            الفصل {n}. الموضوع
            ينجز المناول ما يلي: {objet}، في حضيرة «{chantier}». %s

            الفصل {n}. ما يوفره كل طرف
            {qui apporte quoi}

            الفصل {n}. الأسعار
            الكميات تقديرية: لا يدفع إلا ثمن الأشغال المقيسة والمقبولة.
            {tableau des prix}
            مبلغ العقد، باعتبار الأداء على القيمة المضافة بنسبة {taux de tva}: {montant} ({montant en lettres}).

            الفصل {n}. بداية الأشغال
            تبدأ الأشغال {début}.

            الفصل {n}. الأجل
            ينهي المناول الأشغال في أجل {durée}.

            لا تحتسب في هذا الأجل: {jours non comptés}.

            الفصل {n}. تأخر المناول
            إذا أنهى المناول الأشغال بعد أجله، فعليه {retard}.

            لا يتجاوز هذا المبلغ {plafond du retard}.
            """;

    private static final String BRINGS_AR = """

            الفصل {n}. طلب المواد
            يطلب المناول كتابيا ما على المقاولة توفيره، قبل الحاجة إليه بـ {préavis} على الأقل.
            """;

    private static final String OUR_LATE_AR = """

            الفصل {n}. تأخر المقاولة
            إذا تأخرت المقاولة في توفير ما عليها توفيره، {notre retard}.
            """;

    private static final String LOSSES_AR = """

            الفصل {n}. ضياع المواد
            نسبة الضياع المقبولة هي {pertes}. ما ينقص من المواد فوق هذه النسبة يجب تفسيره.
            """;

    private static final String END_AR = """

            الفصل {n}. القيس
            يقيس الأشغال {qui mesure}.

            يقبل كشف الأشغال {qui accepte}.

            الفصل {n}. الخلاص
            يتم خلاص المناول {paiement}.

            يقدم المناول مع كل طلب خلاص: {papiers}.

            الفصل {n}. التسبقة
            يمكن منح تسبقة في حدود {avance} من مبلغ العقد. ويتم استرجاعها من الكشوف الموالية.

            الفصل {n}. المبلغ المحتجز بعنوان الضمان
            تحتجز المقاولة {retenue} من كل كشف. وترجع هذا المبلغ بعد القبول النهائي أو مقابل ضمان بنكي.

            الفصل {n}. الضمان
            يقدم المناول ضمانا بمبلغ {garantie}.

            الفصل {n}. التغييرات
            كل تغيير في الأشغال أو الأسعار أو الأجل يكتب في ملحق يوقعه الطرفان.""";

    static final List<Text> ALL = List.of(
            text("POSE", "Pose, avec notre matériel", "Il pose le matériel que l'entreprise apporte.", "ويركب المواد التي توفرها المقاولة.", true, true),
            text("SUPPLY", "Fourniture et pose", "Il achète, apporte et pose le matériel.", "ويشتري المواد وينقلها ويركبها.", false, false),
            text("LABOUR", "Main-d'œuvre seule", "Il apporte ses ouvriers et leur petit outillage.", "ويوفر عماله وأدواتهم الصغيرة.", true, true),
            text("WORKS", "Petits ouvrages (regards, massifs, butées)", "Il construit ces ouvrages selon les plans remis par l'entreprise.", "وينجز هذه المنشآت حسب الأمثلة المسلمة من المقاولة.", true, false));

    private StartingTexts() {}

    private static Text text(String code, String label, String what, String whatAr, boolean asks, boolean losses) {
        String fr = WHO.replace("%s", what) + (asks ? BRINGS + OUR_LATE : "") + (losses ? LOSSES : "") + END, ar = WHO_AR.replace("%s", whatAr) + (asks ? BRINGS_AR + OUR_LATE_AR : "") + (losses ? LOSSES_AR : "") + END_AR;
        return new Text(code, label, TITLE, fr, TITLE_AR, ar);
    }
}
