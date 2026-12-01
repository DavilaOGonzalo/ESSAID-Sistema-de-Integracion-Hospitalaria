package com.essaid.user.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class DjangoFederatedRecordsHttpClientTest {
    @Test
    fun parsesHospitalProvenanceAndCentralFhirResources() {
        val client = DjangoFederatedRecordsHttpClient("http://localhost:8000")
        val outcome = client.parse(
            """{"status":"PARTIAL","hospitals":[{"sourceHospital":"HOSPITAL-1","status":"STALE_AVAILABLE","fromCentralCache":true,"records":[{"source_hospital":"HOSPITAL-1","source_patient_id":"1","resource_type":"Encounter","received_at":"2026-11-24T10:00:00Z","normalized_resource":{"resourceType":"Encounter","id":"enc-1"}}]},{"sourceHospital":"HOSPITAL-2","status":"UNAVAILABLE","errorCode":"UPSTREAM_TIMEOUT","records":[]}] }""",
        )

        assertEquals("PARTIAL", outcome.status)
        assertEquals("HOSPITAL-1", outcome.hospitals[0].sourceHospital)
        assertEquals("STALE_AVAILABLE", outcome.hospitals[0].status)
        assertEquals("Encounter", outcome.hospitals[0].records.single().resourceType)
        assertEquals("HOSPITAL-2", outcome.hospitals[1].sourceHospital)
        assertEquals("UPSTREAM_TIMEOUT", outcome.hospitals[1].errorCode)
    }
}
