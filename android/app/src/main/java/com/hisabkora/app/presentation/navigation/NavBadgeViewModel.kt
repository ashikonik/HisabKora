package com.hisabkora.app.presentation.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.data.db.PendingSmsReviewDao
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.domain.sms.DuplicateMatchFinder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class NavBadgeViewModel @Inject constructor(
    repo: TransactionRepository,
    pendingReviewDao: PendingSmsReviewDao,
) : ViewModel() {

    val reviewActionableCount: StateFlow<Int> = combine(
        repo.observeAll(),
        pendingReviewDao.observePending(),
    ) { transactions, pendingSms ->
        val duplicateCount = DuplicateMatchFinder.findPairs(transactions).size
        val flaggedCount = transactions.count { tx ->
            tx.needsReview || tx.category == TransactionCategory.UNCATEGORISED
        }
        pendingSms.size + duplicateCount + flaggedCount
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = 0,
    )
}
