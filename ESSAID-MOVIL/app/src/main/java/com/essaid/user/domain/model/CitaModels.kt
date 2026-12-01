package com.essaid.user.domain.model

data class BloqueHorario(val hora: String, val disponible: Boolean, val scheduleId: Long = 0, val serviceCode: String = "CONS-GEN",val doctorSubject:String="",val doctorName:String="",val site:String="",val room:String="",val fecha:String="")
