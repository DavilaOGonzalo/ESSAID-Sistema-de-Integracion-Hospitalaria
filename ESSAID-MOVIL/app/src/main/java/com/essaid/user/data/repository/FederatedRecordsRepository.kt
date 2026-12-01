package com.essaid.user.data.repository

import com.essaid.user.data.remote.DjangoFederatedRecordsHttpClient
import com.essaid.user.data.remote.FederatedRecordsOutcome

interface FederatedRecordsRepository {
    suspend fun load(token: String): FederatedRecordsOutcome
    suspend fun cached(token:String):FederatedRecordsOutcome? = null
    suspend fun forceRefresh(token:String):FederatedRecordsOutcome = load(token)
}

class DefaultFederatedRecordsRepository(
    private val client: DjangoFederatedRecordsHttpClient,
) : FederatedRecordsRepository {
    override suspend fun load(token: String): FederatedRecordsOutcome = client.load(token)
    override suspend fun cached(token:String):FederatedRecordsOutcome = client.load(token,refresh=false)
    override suspend fun forceRefresh(token:String):FederatedRecordsOutcome = client.load(token,force=true)
}
