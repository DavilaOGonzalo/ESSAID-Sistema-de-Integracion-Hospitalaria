package com.essaid.user.domain.model

sealed interface MisCitasOutcome {
    data class Success(val citas: List<CitaMedica>,val warning:String?=null) : MisCitasOutcome
    data object Empty : MisCitasOutcome
    data class Error(val message:String):MisCitasOutcome
}
