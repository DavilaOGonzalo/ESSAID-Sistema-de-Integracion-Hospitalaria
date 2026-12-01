package com.essaid.user.data.remote

import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.MedicalPasswordOutcome

interface MedicalPasswordDataSource {
    suspend fun changePassword(request: MedicalPasswordChangeRequest): MedicalPasswordOutcome
}
