package com.farmerxential.agri.modules.users.dto.response

import java.util.UUID

data class UserDetailResponse(
    val id: UUID?,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val phone: String,
    val address: String?,
    val state: String?,
    val lga: String?,
    val profilePicture: String?,
    val referenceNo: String?,
    val status: String,
    val roles: List<String>,
    /**
     * Who registered this person, resolved to a name.
     *
     * The id is already on the wire as `createdBy` in the directory row, but a screen showing a
     * person cannot show a UUID, and the alternative — a lookup per row from the client — is a
     * request per farmer against an endpoint the client may not even be allowed to call.
     *
     * Null covers two different things on purpose: nobody created them (self-registration), and
     * the creator's account is gone. Neither is worth a separate field here; the screen says
     * "Unknown" for both because for a reader they are the same fact.
     */
    val createdByName: String? = null,
    /**
     * Who decided the latest verification review, resolved to a name. Null while pending, for a
     * non-farmer, and for the historical rows the V52 backfill could not attribute.
     */
    val reviewedByName: String? = null,
    /**
     * Every verification round this person has been through, newest first. Empty for a non-farmer.
     *
     * Carried on the detail response rather than behind its own endpoint because the profile screen
     * already makes this call and the trail is worthless split across two round trips — a reader
     * comparing "who submitted" against "who rejected" wants both on screen together.
     */
    val reviewHistory: List<ReviewHistoryEntry> = emptyList(),
    val farmer: FarmerProfileDetail? = null,
    val extensionWorker: ExtensionWorkerDetail? = null,
    val officeProfile: OfficeProfileDetail? = null,
)
