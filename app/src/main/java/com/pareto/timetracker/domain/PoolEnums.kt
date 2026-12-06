package com.pareto.timetracker.domain

/** Oturumun nasıl bittiği. */
enum class EndReason {
    /** Uygulama içinden karta dokunarak durdurma. */
    MANUAL_STOP,

    /** Başka bir kategori başlatılınca önceki oturum otomatik bitti. */
    SWITCHED,

    /** Bildirimdeki Durdur butonu. */
    NOTIFICATION_STOP,

    /** Çalışan kategori arşivlenirken oturum kaydedildi. */
    ARCHIVED,

    /** Timer'sız, sonradan elle girilen kayıt. */
    MANUAL_ENTRY,
}

/** Oturumun nereden geldiği. Kart, elle giriş; ileride widget eklenebilir (şema değişmez). */
enum class StartSource {
    CARD,

    /** Sonradan elle girilen kayıt (Geçmiş ekranı). */
    MANUAL_ENTRY,
}

/** Olay günlüğündeki olay türleri. Ayrıntılar docs/VERI_HAVUZU.md içinde. */
enum class EventType {
    CATEGORY_CREATED,
    CATEGORY_UPDATED,
    CATEGORY_ARCHIVED,
    CATEGORY_RESTORED,
    GOAL_CREATED,
    GOAL_UPDATED,
    GOAL_DELETED,
    SESSION_CANCELLED,
    SESSION_DISCARDED,
    SESSION_ADDED_MANUALLY,
    SESSION_DELETED,
    DATA_IMPORTED,
}
