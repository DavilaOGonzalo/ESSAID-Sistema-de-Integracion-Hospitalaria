package com.essaid.user.domain.model

data class CitaMedica(
    val id: String,
    val pacienteId: String,
    val hospitalId: String,
    val fecha: String,
    val hora: String,
    val estado: String,
    val serviceCode: String = "",
    val paymentMode: String = "",
    val price: Double? = null,
    val hospitalName: String = "",
    val serviceName: String = "",
    val doctorName: String = "",
    val currency: String = "PEN",
)
