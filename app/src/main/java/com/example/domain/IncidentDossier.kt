package com.example.domain

data class IncidentDossierCitation(
    val title: String,
    val publisher: String,
    val sourceUrl: String,
    val lastVerified: String,
    val excerpt: String,
)

data class IncidentDossierAction(
    val key: String,
    val title: String,
    val detail: String,
    val priority: String,
    val timeframe: String,
    val completed: Boolean,
)

data class IncidentDossier(
    val summary: String,
    val readinessScore: Int,
    val readinessLevel: String,
    val missingInformation: List<String>,
    val actions: List<IncidentDossierAction>,
    val draft: String,
    val citations: List<IncidentDossierCitation>,
    val confidence: String,
    val grounded: Boolean,
    val usedFallback: Boolean,
    val provider: String,
    val disclaimer: String,
    val offline: Boolean,
)
