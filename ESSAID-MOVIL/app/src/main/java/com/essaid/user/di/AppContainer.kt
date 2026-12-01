package com.essaid.user.di

import com.essaid.user.BuildConfig
import com.essaid.user.data.remote.DjangoJwtLoginHttpClient
import com.essaid.user.data.remote.DjangoMedicalPasswordHttpClient
import com.essaid.user.data.remote.MedicalPasswordDataSource
import com.essaid.user.data.remote.DjangoPatientProfileHttpClient
import com.essaid.user.data.remote.DjangoRegistrationHttpClient
import com.essaid.user.data.remote.DjangoPatientSearchHttpClient
import com.essaid.user.data.remote.PatientProfileDataSource
import com.essaid.user.data.remote.DjangoPatientMedicalHistoryHttpClient
import com.essaid.user.data.remote.PatientMedicalHistoryDataSource
import com.essaid.user.data.remote.DjangoPatientAtencionesHttpClient
import com.essaid.user.data.remote.PatientAtencionesDataSource
import com.essaid.user.data.remote.PatientSearchDataSource
import com.essaid.user.data.remote.UserLoginDataSource
import com.essaid.user.data.remote.UserRegistrationDataSource
import com.essaid.user.data.repository.DefaultPatientProfileRepository
import com.essaid.user.data.repository.DefaultPatientMedicalHistoryRepository
import com.essaid.user.data.repository.DefaultPatientSearchRepository
import com.essaid.user.data.repository.DefaultPatientAtencionesRepository
import com.essaid.user.data.repository.DefaultUserLoginRepository
import com.essaid.user.data.repository.DefaultUserRegistrationRepository
import com.essaid.user.data.repository.PatientProfileRepository
import com.essaid.user.data.repository.PatientMedicalHistoryRepository
import com.essaid.user.data.repository.PatientAtencionesRepository
import com.essaid.user.data.repository.PatientSearchRepository
import com.essaid.user.data.repository.UserLoginRepository
import com.essaid.user.data.repository.UserRegistrationRepository
import com.essaid.user.data.repository.HospitalServicesRepository
import com.essaid.user.data.repository.CitaRepository
import com.essaid.user.data.repository.HospitalRepository
import com.essaid.user.data.remote.DjangoCitaHttpDataSource
import com.essaid.user.data.remote.DjangoFederatedRecordsHttpClient
import com.essaid.user.data.remote.DjangoHospitalHttpDataSource
import com.essaid.user.data.repository.DefaultFederatedRecordsRepository
import com.essaid.user.data.repository.FederatedRecordsRepository

object AppContainer {
    val registrationRepository: UserRegistrationRepository by lazy {
        DefaultUserRegistrationRepository(registrationDataSource())
    }

    val loginRepository: UserLoginRepository by lazy {
        DefaultUserLoginRepository(
            dataSource = loginDataSource(),
            medicalPasswordDataSource = medicalPasswordDataSource(),
        )
    }

    val patientProfileRepository: PatientProfileRepository by lazy {
        DefaultPatientProfileRepository(patientProfileDataSource())
    }

    val patientSearchRepository: PatientSearchRepository by lazy {
        DefaultPatientSearchRepository(patientSearchDataSource())
    }

    val patientMedicalHistoryRepository: PatientMedicalHistoryRepository by lazy {
        DefaultPatientMedicalHistoryRepository(patientMedicalHistoryDataSource())
    }

    val patientAtencionesRepository: PatientAtencionesRepository by lazy {
        DefaultPatientAtencionesRepository(patientAtencionesDataSource())
    }

    val hospitalServicesRepository: HospitalServicesRepository by lazy {
        HospitalServicesRepository(DjangoHospitalHttpDataSource(BuildConfig.ESSAID_API_BASE_URL))
    }

    val citaRepository: CitaRepository by lazy {
        CitaRepository(DjangoCitaHttpDataSource(BuildConfig.ESSAID_API_BASE_URL))
    }

    val hospitalRepository: HospitalRepository by lazy {
        HospitalRepository(DjangoHospitalHttpDataSource(BuildConfig.ESSAID_API_BASE_URL))
    }

    val federatedRecordsRepository: FederatedRecordsRepository by lazy {
        DefaultFederatedRecordsRepository(DjangoFederatedRecordsHttpClient(BuildConfig.ESSAID_API_BASE_URL))
    }

    private fun registrationDataSource(): UserRegistrationDataSource =
        DjangoRegistrationHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun loginDataSource(): UserLoginDataSource =
        DjangoJwtLoginHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun medicalPasswordDataSource(): MedicalPasswordDataSource =
        DjangoMedicalPasswordHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun patientProfileDataSource(): PatientProfileDataSource =
        DjangoPatientProfileHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun patientSearchDataSource(): PatientSearchDataSource =
        DjangoPatientSearchHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun patientMedicalHistoryDataSource(): PatientMedicalHistoryDataSource =
        DjangoPatientMedicalHistoryHttpClient(BuildConfig.ESSAID_API_BASE_URL)

    private fun patientAtencionesDataSource(): PatientAtencionesDataSource =
        DjangoPatientAtencionesHttpClient(BuildConfig.ESSAID_API_BASE_URL)
}
