package com.theblankstate.preamble.share

import com.theblankstate.preamble.collab.InviteLink

/**
 * Pure logic for share-caption construction (Requirement 11).
 *
 * Every caption carries the body text describing the shared moment (from
 * [ShareableContent.captionBody], already in the user's language), plus
 * a trailing invite-link line built from the sharer's normalized Preamble_ID —
 * but only when a Preamble_ID is present (Requirements 11.1, 11.2). When the id
 * is blank or null the body is still produced (so the image is still shareable)
 * with the link line omitted (Requirement 11.3). The embedded link always uses
 * the normalized form, delegated to [InviteLink.build].
 *
 * This object is deliberately free of Android and Firebase dependencies so the
 * caption rule can be exercised directly by JVM property-based tests (Property 4).
 */
object ShareCaption {

    /**
     * Builds the share caption (Requirements 11.1–11.3).
     *
     * Returns [body], plus a trailing line containing
     * `InviteLink.build(normalizedPreambleId)` when [normalizedPreambleId] is
     * non-blank; when it is blank or null, returns the body with no link line.
     */
    fun build(body: String, normalizedPreambleId: String?): String {
        return if (normalizedPreambleId.isNullOrBlank()) {
            body
        } else {
            body + "\n\n" + InviteLink.build(normalizedPreambleId)
        }
    }
}
