package com.farmerxential.agri.contracts.media

/**
 * What `uploaded_media.entity_type` can say.
 *
 * [USER] covers both kinds of photo, including a farm's: a farm photo is attributed to the FARMER,
 * because the same photo across two farmers is the fraud worth catching, while the same photo on
 * two of one farmer's own fields is merely untidy.
 */
object MediaOwner {
    const val USER = "user"
}
