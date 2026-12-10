package com.farmerxential.agri.contracts.identity

import com.farmerxential.agri.contracts.tenant.TenantType

/**
 * What kind of account this is: does it run the platform, run one organisation, or work inside one?
 *
 * ## Why this is derived and never stored
 *
 * "OWNER" answers the wrong question. Roles are per-tenant and every tenant seeds its own OWNER and
 * SUPER_ADMIN, so the name tells you what someone may do *inside* an organisation and nothing about
 * which organisation that is. Two people both labelled OWNER can be the operator of the whole
 * estate and the owner of one customer — and until now, nothing on screen told them apart.
 *
 * This cannot be a role, and that is not a style preference. `roles` is unique on
 * `(tenant_id, name)` and role creation takes a free-text name scoped to the caller's own tenant,
 * behind a permission every tenant admin holds. So any tenant admin can create a role called
 * PLATFORM_OWNER and assign it to themselves — and anyone can self-register an organisation and
 * become its admin. A role name is therefore something a stranger can mint, which makes it fine for
 * labelling and useless for deciding.
 *
 * What cannot be forged is which tenant the account belongs to, and its type is read from the
 * database. So this is computed from that, on the server, every time it is asked for. Nobody grants
 * it, nobody can assign it to themselves, and there is no row to fall out of date.
 *
 * ## What it is not
 *
 * Not an authorisation decision. Endpoints stay guarded by [com.farmerxential.agri.core.security]'s
 * Authz.PLATFORM_OWNER, which performs the same tenant-type check independently. This exists so that
 * people, screens and audit trails can say plainly which kind of account acted — not so anything can
 * skip asking.
 */
enum class AccountKind {
    /** Runs the estate: an admin of the PLATFORM tenant. */
    PLATFORM_OWNER,

    /** Runs one customer organisation. */
    TENANT_OWNER,

    /** Works inside an organisation — extension worker, office user, farmer. */
    MEMBER;

    companion object {
        /**
         * Roles that mean "runs this organisation", whichever organisation that is. Mirrors
         * Authz.PLATFORM_OWNERS, which is the list the real guard checks; the two describe the same
         * seniority and are deliberately the same set.
         */
        private val OWNING_ROLES = setOf("SUPER_ADMIN", "OWNER")

        /**
         * [tenantType] decides platform from customer; [roleNames] decides owner from member. A null
         * tenant type means we could not establish which organisation this is, which is never a
         * reason to conclude "platform" — so it falls to the ordinary side.
         */
        fun of(tenantType: TenantType?, roleNames: Collection<String>): AccountKind {
            val owns = roleNames.any { it.trim().uppercase() in OWNING_ROLES }
            return when {
                !owns -> MEMBER
                tenantType == TenantType.PLATFORM -> PLATFORM_OWNER
                else -> TENANT_OWNER
            }
        }
    }
}
