package com.secureauth.authenticator.domain

import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.usecase.DuplicateDetector
import com.secureauth.authenticator.domain.usecase.DuplicateReason
import com.secureauth.authenticator.domain.usecase.ImportCandidate
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.testutil.FakeAccountRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateDetectorTest {
    private val s1 = Base32.decode("JBSWY3DPEHPK3PXP")
    private val s2 = Base32.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
    private val s3 = Base32.decode("MFRGGZDFMZTWQ2LKNNWG23TPOA")

    @Test
    fun detectsSameSecretSameLabelAndUnique() = runTest {
        val repo = FakeAccountRepository()
        repo.addAccount(NewAccount("GitHub", "octocat", s1.copyOf()))
        repo.addAccount(NewAccount("Google", "me@gmail.com", s2.copyOf()))
        val d = DuplicateDetector(repo)

        assertEquals(DuplicateReason.SAME_SECRET, d.findDuplicate(ImportCandidate("Other", "name", s1.copyOf()))?.reason)
        val label = d.findDuplicate(ImportCandidate(" google ", "ME@GMAIL.COM", s3.copyOf()))
        assertEquals(DuplicateReason.SAME_LABEL, label?.reason)
        assertEquals("Google", label?.existing?.issuer)
        assertNull(d.findDuplicate(ImportCandidate("GitLab", "octocat", s3.copyOf())))
    }

    @Test
    fun sameSecretTakesPriorityOverLabelMatch() = runTest {
        val repo = FakeAccountRepository()
        repo.addAccount(NewAccount("A", "x", s2.copyOf()))
        repo.addAccount(NewAccount("B", "y", s1.copyOf()))
        val m = DuplicateDetector(repo).findDuplicate(ImportCandidate("A", "x", s1.copyOf()))
        assertEquals(DuplicateReason.SAME_SECRET, m?.reason)
        assertEquals("B", m?.existing?.issuer)
    }

    @Test
    fun emptyRepositoryHasNoDuplicates() = runTest {
        assertNull(DuplicateDetector(FakeAccountRepository()).findDuplicate(ImportCandidate("A", "b", s1)))
    }
}
