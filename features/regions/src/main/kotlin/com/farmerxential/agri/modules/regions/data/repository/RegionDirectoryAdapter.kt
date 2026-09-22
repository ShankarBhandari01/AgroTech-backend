package com.farmerxential.agri.modules.regions.data.repository

import com.farmerxential.agri.contracts.regions.RegionBrief
import com.farmerxential.agri.contracts.regions.RegionDirectory
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RegionDirectoryAdapter(private val regions: RegionRepositoryPort) : RegionDirectory {
    override fun findAll(): Flow<RegionBrief> = regions.findAll().map { it.brief() }
    override fun findAllById(ids: Collection<UUID>): Flow<RegionBrief> = regions.findAllById(ids).map { it.brief() }
    override suspend fun findById(id: UUID): RegionBrief? = regions.findById(id)?.brief()
    override suspend fun findByName(name: String): RegionBrief? = regions.findByName(name)?.brief()

    private fun Region.brief() = RegionBrief(id, name, latitude, longitude)
}
