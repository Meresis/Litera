package com.litera.app.domain.model

data class SavedLibraryFilter(
    val id: String = "",
    val name: String = "",
    val filter: BookFilter = BookFilter(),
    val sort: BookSort = BookSort.DATE_ADDED_DESC
)

fun BookFilter.hasActiveCriteria(): Boolean =
    query.isNotBlank() || activeFilterCount > 0
