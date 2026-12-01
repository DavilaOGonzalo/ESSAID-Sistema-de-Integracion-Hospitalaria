package com.essaid.user.data.repository

import com.essaid.user.data.remote.DoctorProfileDataSource
import com.essaid.user.domain.model.DoctorProfileOutcome
import com.essaid.user.domain.model.DoctorProfileUpdateForm
import com.essaid.user.domain.model.DoctorProfileUpdateOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

interface DoctorProfileRepository {
    suspend fun getProfile(token: String): DoctorProfileOutcome
    suspend fun updateProfile(token: String, form: DoctorProfileUpdateForm): DoctorProfileUpdateOutcome
}

class DefaultDoctorProfileRepository(
    private val dataSource: DoctorProfileDataSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DoctorProfileRepository {
    override suspend fun getProfile(token: String): DoctorProfileOutcome = withContext(ioDispatcher) {
        try {
            dataSource.getProfile(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            DoctorProfileOutcome.Error("No se pudo conectar con EssAid. Revisa tu conexión.")
        } catch (_: Exception) {
            DoctorProfileOutcome.Error("Ocurrió un error al consultar el perfil médico.")
        }
    }

    override suspend fun updateProfile(token: String, form: DoctorProfileUpdateForm): DoctorProfileUpdateOutcome = withContext(ioDispatcher) {
        try {
            dataSource.updateProfile(token, form)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            DoctorProfileUpdateOutcome.Error("No se pudo conectar con EssAid. Revisa tu conexión.")
        } catch (_: Exception) {
            DoctorProfileUpdateOutcome.Error("Ocurrió un error al actualizar el perfil médico.")
        }
    }
}
