/**
 * T230 (docs/core/arabe.md): the words of the site pages in Arabic, shown under the French word when the person asks for it.
 * One line per French word, written exactly as on the button. A word that is not here stays in French only.
 * To correct a word: change it here, nothing else. The list must be read by a person who reads Arabic and knows a site.
 */
export const ARABIC_WORDS: Readonly<Record<string, string>> = {
  // The menu
  'Accueil': 'الرئيسية', 'Mes saisies': 'تسجيلاتي', 'Fiche du jour': 'ورقة اليوم', 'La journée': 'يوم العمل', 'Fiches du jour': 'أوراق اليوم', 'Ma caisse': 'صندوقي', 'Problèmes': 'المشاكل', 'Arrêts': 'التوقفات',
  'En plus': 'أشغال إضافية', 'Essais': 'التجارب', 'Chantier': 'الحضيرة', 'Chantiers': 'الحضائر', 'Achats': 'الشراءات', 'Stock': 'المخزن', 'Argent': 'المال', 'Réglages': 'الإعدادات', 'Menu': 'القائمة',
  'La semaine': 'الأسبوع', 'Réunion': 'الاجتماع', 'Pointage': 'الحضور', 'Demandes': 'الطلبات', 'Signalements': 'البلاغات', 'Saisies': 'التسجيلات', 'À écouter': 'للاستماع', 'Aujourd\'hui': 'اليوم',
  'À faire': 'للقيام به', 'À faire aujourd\'hui': 'مهام اليوم', 'Mes demandes': 'طلباتي', 'Mes papiers': 'أوراقي', 'Engins': 'الآلات', 'Liste': 'القائمة',
  // What a person starts
  'Dire': 'تكلّم', 'J\'ai besoin de…': 'أحتاج إلى…', 'Bon de caisse': 'وصل صندوق', 'Problème': 'مشكل', 'Signaler un problème': 'الإعلام بمشكل', 'Sortie': 'إخراج', 'Sortir du matériel': 'إخراج سلعة',
  'Réception': 'استلام', 'Réceptionner': 'استلام سلعة', 'Photo d\'une livraison': 'صورة تسليم', 'Déposer un papier': 'إرسال ورقة', 'Travail': 'العمل', 'Travail réalisé': 'العمل المنجز',
  'Engin en panne': 'آلة معطّبة', 'Engins à réparer': 'آلات للإصلاح', 'Arrêt': 'توقف', 'Arrêt de chantier': 'توقف الحضيرة', 'Travail en plus': 'عمل إضافي', 'Essai': 'تجربة', 'Essai du chantier': 'تجربة في الحضيرة',
  // The sheet of the day
  'Équipe': 'الفريق', 'Jour': 'اليوم', 'Article du jour': 'عمل اليوم', 'Nos gens': 'عمّالنا', 'Personnes': 'العمّال', 'Autres personnes, sans nom': 'عمّال آخرون بدون اسم', 'Présent': 'حاضر', 'Demi-journée': 'نصف يوم',
  'Absent': 'غائب', 'Tous présents': 'الكل حاضر', 'Ajouter une personne': 'إضافة عامل', 'Ajouter un métier': 'إضافة مهنة', 'Écrire un autre engin': 'كتابة آلة أخرى', '8 h pour tous': '8 ساعات للجميع',
  'A travaillé': 'اشتغلت', 'En panne': 'معطّبة', 'En attente': 'في الانتظار', 'Arrêt pluie': 'توقف بسبب المطر', 'Pluie': 'مطر', 'Gasoil mis': 'المازوط', 'Quantité faite': 'الكمية المنجزة',
  'Un autre article fait': 'عمل منجز آخر', 'Note': 'ملاحظة', 'Enregistrer la fiche': 'تسجيل الورقة', 'Conditions du chantier': 'ظروف الحضيرة', 'Sol': 'التربة', 'Eau': 'الماء', 'Profondeur': 'العمق', 'Accès': 'المسلك', 'Météo': 'الطقس',
  // Photos, voice, forms
  'Photo': 'صورة', 'Photos': 'صور', 'Prendre une photo': 'التقاط صورة', 'Choisir': 'اختيار', 'Retirer': 'حذف', 'Message vocal': 'رسالة صوتية', 'Matériel': 'سلعة', 'Engin': 'آلة', 'Autre chose': 'شيء آخر',
  'Quel matériel ?': 'أي سلعة؟', 'Quel engin ?': 'أي آلة؟', 'Quel métier ?': 'أي مهنة؟', 'Pour quoi ?': 'لماذا؟', 'Pourquoi ?': 'لماذا؟', 'De quoi avez-vous besoin ?': 'ماذا تحتاج؟', 'Combien ?': 'كم؟', 'Quantité': 'الكمية',
  'Montant': 'المبلغ', 'Urgent': 'عاجل', 'En quelques mots': 'باختصار', 'Quel problème': 'أي مشكل', 'Qui': 'من',
  // Buttons and states
  'Enregistrer': 'تسجيل', 'Envoyer': 'إرسال', 'Annuler': 'إلغاء', 'Fermer': 'إغلاق', 'Ajouter': 'إضافة', 'Modifier': 'تغيير', 'Changer': 'تغيير', 'Voir': 'عرض', 'Réessayer': 'إعادة المحاولة', 'Chercher': 'بحث',
  'Envoyer la demande': 'إرسال الطلب', 'Envoyer le papier': 'إرسال الورقة', 'Nouveau ticket': 'وصل جديد', 'Voir la journée': 'عرض اليوم', 'Métiers et engins': 'المهن والآلات', 'Filtres': 'تصفية', 'Tout voir': 'عرض الكل',
  'Fait': 'تمّ', 'En partie': 'جزئيا', 'Pas fait': 'لم يتمّ', 'En retard': 'متأخر', 'À décider': 'في انتظار القرار', 'Acceptée': 'مقبول', 'Refusée': 'مرفوض', 'Terminée': 'انتهى', 'Retirée': 'ملغى',
  'J\'ai tout reçu': 'استلمت كل شيء', 'Il en manque': 'ينقص شيء', 'Compter ma caisse': 'عدّ صندوقي', 'Fermer sans enregistrer': 'إغلاق بدون تسجيل', 'Continuer à écrire': 'مواصلة الكتابة',
};
