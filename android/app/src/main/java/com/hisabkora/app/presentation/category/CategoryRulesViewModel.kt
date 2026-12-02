package com.hisabkora.app.presentation.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.category.MerchantCategoryRule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CategoryRulesViewModel @Inject constructor(
    private val repo: CategoryRuleRepository,
) : ViewModel() {

    val rules: StateFlow<List<MerchantCategoryRule>> = repo.observeAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    fun deleteRule(merchantKey: String) {
        viewModelScope.launch {
            repo.deleteRule(merchantKey)
        }
    }
}
