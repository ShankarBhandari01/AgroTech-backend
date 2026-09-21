package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.modules.users.farmers.data.entity.FarmerProfileEntity
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerRow
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmerR2dbcRepository : CoroutineCrudRepository<FarmerProfileEntity, UUID> {

    suspend fun findByUserId(userId: UUID): FarmerProfileEntity?

    @Query("""
        SELECT * FROM farmer_profiles
        WHERE tenant_id = :tenantId
        ORDER BY vulnerability_score DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findRankedFarmersByTenant(tenantId: UUID, limit: Int, offset: Int): Flow<FarmerProfileEntity>

    suspend fun countByTenantId(tenantId: UUID): Long

    @Query("""
        SELECT COUNT(*) FROM farmer_profiles
        WHERE tenant_id = :tenantId AND vulnerability_score >= :threshold
    """)
    suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long

    @Query("""
        SELECT * FROM farmer_profiles
        WHERE tenant_id = :tenantId
          AND (:lga IS NULL OR lga = :lga)
          AND (:verificationStatus IS NULL OR verification_status = :verificationStatus)
          AND (:minRiskScore IS NULL OR vulnerability_score >= :minRiskScore)
        ORDER BY vulnerability_score DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        limit: Int,
        offset: Int
    ): Flow<FarmerProfileEntity>

    /**
     * Single-query ranked-farmers read: joins `users` so each row carries the farmer's identity
     * (name/email/phone/address) alongside the profile — no second lookup, no N+1. `user_id` is
     * selected twice (as `id` and `user_id`) to fill both fields the frontend reads. Each farmer's
     * plots are bundled into a single `farms` column via a correlated json_agg of json_build_object
     * — one round trip, no N+1 — and cast to text (with the JSONB details/farm_coordinates likewise
     * cast) so R2DBC maps it onto RankedFarmerRow.farms (a String); FarmerService parses it into a
     * typed List<FarmResponse>. COALESCE guarantees a `[]` for a farmer with no plots. The lga
     * filter matches farmers who own a plot in that lga (lga now lives on farms, not the profile).
     */
    @Query("""
        SELECT
            fp.user_id AS id,
            fp.user_id AS user_id,
            u.first_name, u.last_name, u.email, u.phone, u.address,
            u.created_by, u.status,
            u.profile_picture, fp.nin, fp.gender, fp.date_of_birth,
            fp.household_size, fp.dependents, fp.education_level,
            fp.income_band, fp.shocks_experienced::text AS shocks_experienced,
            fp.support_received, fp.market_access, fp.distance_to_market,
            fp.vulnerability_score, fp.verification_status, fp.rejection_reason,
            fp.created_at, fp.updated_at,
            COALESCE(
                (SELECT json_agg(json_build_object(
                    'id', f.id,
                    'farmerProfileId', f.farmer_profile_id,
                    'regionId', f.region_id,
                    'farmSize', f.farm_size,
                    'latitude', f.latitude,
                    'longitude', f.longitude,
                    'location', f.location,
                    'state', f.state,
                    'lga', f.lga,
                    'landTenure', f.land_tenure,
                    'farmPhoto', f.farm_photo,
                    'productionType', f.production_type,
                    'cropIds', COALESCE(
                        (SELECT json_agg(fc.crop_id) FROM farm_crops fc WHERE fc.farm_id = f.id),
                        '[]'::json),
                    'fish', (SELECT json_build_object(
                                'cultureSystem', fu.culture_system,
                                'unitCount', fu.unit_count,
                                'unitSize', fu.unit_size,
                                'stockingQuantity', fu.stocking_quantity,
                                'productionStage', fu.production_stage,
                                'waterSource', fu.water_source,
                                'feedType', fu.feed_type,
                                'feedAffordability', fu.feed_affordability,
                                'speciesOther', fu.species_other,
                                'species', COALESCE((SELECT json_agg(s.species)
                                                       FROM fish_unit_species s
                                                      WHERE s.farm_id = fu.farm_id), '[]'::json))
                               FROM fish_units fu WHERE fu.farm_id = f.id),
                    'livestock', (SELECT json_build_object(
                                'housingSystem', lh.housing_system,
                                'waterAccess', lh.water_access,
                                'veterinaryAccess', lh.veterinary_access,
                                'recentLosses', CASE WHEN lh.recent_loss_count IS NULL THEN NULL
                                                     ELSE json_build_object(
                                                        'count', lh.recent_loss_count,
                                                        'cause', COALESCE(lh.recent_loss_cause, 'UNKNOWN'))
                                                END,
                                'animals', COALESCE((SELECT json_agg(json_build_object(
                                                        'animalTypeId', la.animal_type_id,
                                                        'count', la.animal_count,
                                                        'purpose', la.purpose,
                                                        'feedType', la.feed_type,
                                                        'feedAffordability', la.feed_affordability))
                                                       FROM livestock_animals la
                                                      WHERE la.farm_id = lh.farm_id), '[]'::json))
                               FROM livestock_holdings lh WHERE lh.farm_id = f.id),
                    'farmCoordinates', f.farm_coordinates::text,
                    'createdAt', f.created_at,
                    'updatedAt', f.updated_at
                 ) ORDER BY f.created_at)
                 FROM farms f WHERE f.farmer_profile_id = fp.user_id),
                '[]'::json
            )::text AS farms
        FROM farmer_profiles fp
        INNER JOIN users u ON u.id = fp.user_id
        WHERE fp.tenant_id = :tenantId
          AND (:lga IS NULL OR EXISTS (
                SELECT 1 FROM farms f2 WHERE f2.farmer_profile_id = fp.user_id AND f2.lga = :lga))
          AND (:verificationStatus IS NULL OR fp.verification_status = :verificationStatus)
          AND (:minRiskScore IS NULL OR fp.vulnerability_score >= :minRiskScore)
          AND (:createdBy IS NULL OR u.created_by = :createdBy)
        ORDER BY fp.vulnerability_score DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findFilteredRankedFarmersWithUser(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        createdBy: UUID?,
        limit: Int,
        offset: Int
    ): Flow<RankedFarmerRow>

    @Query("""
        SELECT COUNT(*) FROM farmer_profiles fp
        INNER JOIN users u ON u.id = fp.user_id
        WHERE fp.tenant_id = :tenantId
          AND (:lga IS NULL OR EXISTS (
                SELECT 1 FROM farms f2 WHERE f2.farmer_profile_id = fp.user_id AND f2.lga = :lga))
          AND (:verificationStatus IS NULL OR fp.verification_status = :verificationStatus)
          AND (:minRiskScore IS NULL OR fp.vulnerability_score >= :minRiskScore)
          AND (:createdBy IS NULL OR u.created_by = :createdBy)
    """)
    suspend fun countFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        createdBy: UUID?
    ): Long
}
