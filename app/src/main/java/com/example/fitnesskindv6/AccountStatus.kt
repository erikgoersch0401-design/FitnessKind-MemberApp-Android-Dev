package com.example.fitnesskindv6

import com.google.firebase.firestore.DocumentSnapshot

/**
 * Verbindliche Status-Regel für alle Systeme (Android-App, WebApp, WebTool):
 * Der Status steht ausschließlich in `accountStatus` in `users/{uid}`.
 *
 * Vier Stufen:
 * - [MEMBER] Mitglied mit aktivem Vertrag
 * - [PROSPECT] Interessent (registriert, schaut sich die App an)
 * - [GUEST] Gast (keine Daten hinterlegt, weniger Funktionen)
 * - [FORMER_MEMBER] Interessent (ehemalig): war Mitglied, Vertrag geendet.
 *   Nur aus [MEMBER] erreichbar, niemals durch Registrierung und niemals
 *   aus [PROSPECT] oder [GUEST]. Von hier geht es maximal zurück auf [MEMBER].
 *   Zweck: In der Verwaltung erkennbar, wer schon mal Mitglied war
 *   (z. B. für ein neues Angebot).
 *
 * Kein Login schreibt einen Status. Pause/Ruhezeit bleibt [MEMBER].
 */
object AccountStatus {
    const val MEMBER = "member"
    const val PROSPECT = "prospect"
    const val GUEST = "guest"
    const val FORMER_MEMBER = "former_member"

    private val VALID = setOf(MEMBER, PROSPECT, GUEST, FORMER_MEMBER)

    /** Unbekannt/fehlend (noch nicht migriert) gilt als Interessent. */
    fun normalize(value: String?): String {
        val s = value?.trim()?.lowercase().orEmpty()
        return if (s in VALID) s else PROSPECT
    }

    fun isMember(value: String?): Boolean = normalize(value) == MEMBER
    fun isProspect(value: String?): Boolean = normalize(value) == PROSPECT
    fun isGuest(value: String?): Boolean = normalize(value) == GUEST
    fun isFormerMember(value: String?): Boolean = normalize(value) == FORMER_MEMBER

    /** Status ausschließlich aus dem Cloud-Dokument lesen, nie ableiten. */
    fun fromFirestoreDocument(doc: DocumentSnapshot): String =
        normalize(doc.getString("accountStatus"))

    /**
     * Erlaubte Übergänge. former_member nur aus member (Vertragsende),
     * von former_member maximal zurück auf member.
     */
    fun canTransition(from: String?, to: String?): Boolean {
        val f = normalize(from)
        val t = normalize(to)
        if (f == t) return true
        return when (t) {
            FORMER_MEMBER -> f == MEMBER
            MEMBER -> f == PROSPECT || f == GUEST || f == FORMER_MEMBER
            PROSPECT -> f == GUEST
            GUEST -> false
            else -> false
        }
    }
}
