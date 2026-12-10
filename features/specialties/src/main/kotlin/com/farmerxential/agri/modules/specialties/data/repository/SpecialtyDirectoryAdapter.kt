package com.farmerxential.agri.modules.specialties.data.repository

import com.farmerxential.agri.contracts.specialties.SpecialtyDirectory
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class SpecialtyDirectoryAdapter(private val specialties: SpecialtyRepositoryPort) : SpecialtyDirectory {
    override suspend fun nameOf(id: UUID): String? = specialties.findById(id)?.name
}
