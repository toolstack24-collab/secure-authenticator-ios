package com.secureauth.authenticator.domain.usecase

import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.repository.AccountRepository
import java.security.MessageDigest

/** Candidate for import, described by label and raw secret. */
class ImportCandidate(val issuer: String, val accountName: String, val secret: ByteArray)

enum class DuplicateReason { SAME_SECRET, SAME_LABEL }

data class DuplicateMatch(val existing: Account, val reason: DuplicateReason)

/**
 * An account is a duplicate if it uses exactly the same secret (the same credential, whatever its label),
 * or if both issuer and account name match an existing account (case-insensitive).
 */
class DuplicateDetector(private val repository: AccountRepository) {

    suspend fun findDuplicate(candidate: ImportCandidate): DuplicateMatch? =
        findDuplicate(candidate, repository.getAccounts()) { repository.getSecret(it.id) }

    companion object {
        fun sameLabel(a: Account, issuer: String, accountName: String) =
            a.issuer.trim().equals(issuer.trim(), ignoreCase = true) &&
                a.accountName.trim().equals(accountName.trim(), ignoreCase = true)

        suspend fun findDuplicate(
            candidate: ImportCandidate,
            existing: List<Account>,
            secretOf: suspend (Account) -> ByteArray,
        ): DuplicateMatch? {
            var labelMatch: DuplicateMatch? = null
            for (account in existing) {
                val secret = secretOf(account)
                val sameSecret = try {
                    MessageDigest.isEqual(secret, candidate.secret)
                } finally {
                    secret.fill(0)
                }
                if (sameSecret) return DuplicateMatch(account, DuplicateReason.SAME_SECRET)
                if (labelMatch == null && sameLabel(account, candidate.issuer, candidate.accountName)) {
                    labelMatch = DuplicateMatch(account, DuplicateReason.SAME_LABEL)
                }
            }
            return labelMatch
        }
    }
}
