package com.essaid.user.domain.model

data class MedicoHospitalario(val subject: String, val nombre: String, val especialidad: String = "")

data class ServicioMedico(
    val id: String,
    val hospitalId: String,
    val nombreServicio: String,
    val descripcion: String,
    val costoReferencial: Double,
    val disponible: Boolean,
    val accessType: String = "DIRECT",
    val requiresAuthorization: Boolean = false,
    val paymentMode: String = "IN_PERSON",
    val specialty: String = "",
    val doctors: List<MedicoHospitalario> = emptyList(),
)
