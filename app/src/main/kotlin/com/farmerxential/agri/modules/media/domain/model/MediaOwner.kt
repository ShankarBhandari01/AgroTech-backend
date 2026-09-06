package com.farmerxential.agri.modules.media.domain.model

/**
 * What `uploaded_media.entity_type` can say.
 *
 * A constant rather than a literal at each promote site, because the duplicate check and the
 * reviewer lookup both filter on it — three call sites agreeing by coincidence is how one of them
 * ends up writing "users" and quietly matching nothing.
 *
 * [USER] covers both kinds of photo, including a farm's. The farm photo is attributed to the
 * FARMER, not the plot: a photo shared between two of one farmer's own fields is untidy, while the
 * same photo on two farmers is the fraud this exists to catch — so the person is the unit the
 * comparison is scoped by, and the person is a user id.
 */
object MediaOwner {
    const val USER = "user"
}
