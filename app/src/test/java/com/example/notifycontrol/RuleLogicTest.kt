package com.example.notifycontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleLogicTest {

    private val pkg = "com.whatsapp"

    //Helpers

    // Builds a rule so each test only mentions the fields it cares about.
    // Defaults to an app-wide MUTE rule for WhatsApp.
    private fun rule(
        action: Action = Action.MUTE,
        packageName: String = pkg,
        channelId: String? = null,
        conversationId: String? = null,
        senderName: String? = null,
        expiresAt: Long? = null,
        durationMs: Long? = if (expiresAt != null) 3_600_000L else null,
        intervalMs: Long? = null,
        overflowMode: OverflowMode? = null,
        enabled: Boolean = true
    ) = Rule(
        action = action,
        packageName = packageName,
        channelId = channelId,
        conversationId = conversationId,
        senderName = senderName,
        expiresAt = expiresAt,
        durationMs = durationMs,
        intervalMs = intervalMs,
        overflowMode = overflowMode,
        enabled = enabled
    )

    private fun throttleRule(
        conversationId: String? = null,
        senderName: String? = null
    ) = rule(
        action = Action.THROTTLE,
        conversationId = conversationId,
        senderName = senderName,
        intervalMs = 60_000L,
        overflowMode = OverflowMode.DROP
    )

    private fun info(
        packageName: String = pkg,
        channelId: String? = null,
        conversationId: String? = null,
        senderName: String? = null
    ) = NotifInfo(packageName, channelId, conversationId, senderName)

    //specificity

    @Test
    fun specificity_appOnlyRule_isZero() {
        assertEquals(0, specificity(rule()))
    }

    @Test
    fun specificity_senderOnly_isEight() {
        assertEquals(8, specificity(rule(senderName = "Alex")))
    }

    @Test
    fun specificity_conversationOnly_isFour() {
        assertEquals(4, specificity(rule(conversationId = "c1")))
    }

    @Test
    fun specificity_channelOnly_isTwo() {
        assertEquals(2, specificity(rule(channelId = "ch1")))
    }

    @Test
    fun specificity_allThreeFields_isFourteen() {
        assertEquals(14, specificity(rule(channelId = "ch1", conversationId = "c1", senderName = "Alex")))
    }

    @Test
    fun specificity_senderOutranksConversationAndChannelCombined() {
        val sender = rule(senderName = "Alex")
        val conversationAndChannel = rule(conversationId = "c1", channelId = "ch1")
        assertTrue(specificity(sender) > specificity(conversationAndChannel))
    }

    @Test
    fun specificity_conversationOutranksChannel() {
        assertTrue(specificity(rule(conversationId = "c1")) > specificity(rule(channelId = "ch1")))
    }

    //Matches

    @Test
    fun matches_differentPackage_isFalse() {
        assertFalse(matches(rule(), info(packageName = "com.other.app")))
    }

    @Test
    fun matches_appOnlyRule_matchesAnyNotificationFromThatApp() {
        val r = rule()
        assertTrue(matches(r, info()))
        assertTrue(matches(r, info(senderName = "Alex", conversationId = "c1", channelId = "ch1")))
    }

    @Test
    fun matches_senderRule_matchesThatSender() {
        assertTrue(matches(rule(senderName = "Alex"), info(senderName = "Alex")))
    }

    @Test
    fun matches_senderRule_doesNotMatchOtherSender() {
        assertFalse(matches(rule(senderName = "Alex"), info(senderName = "Sam")))
    }

    @Test
    fun matches_senderRule_doesNotMatchNullSender() {
        assertFalse(matches(rule(senderName = "Alex"), info(senderName = null)))
    }

    @Test
    fun matches_conversationRule_matchesSameConversation() {
        assertTrue(matches(rule(conversationId = "c1"), info(conversationId = "c1")))
    }

    @Test
    fun matches_conversationRule_doesNotMatchOtherConversation() {
        assertFalse(matches(rule(conversationId = "c1"), info(conversationId = "c2")))
    }

    @Test
    fun matches_conversationRule_doesNotMatchNullConversation() {
        assertFalse(matches(rule(conversationId = "c1"), info(conversationId = null)))
    }

    @Test
    fun matches_channelRule_requiresSameChannel() {
        val r = rule(channelId = "ch1")
        assertTrue(matches(r, info(channelId = "ch1")))
        assertFalse(matches(r, info(channelId = "ch2")))
        assertFalse(matches(r, info(channelId = null)))
    }

    @Test
    fun matches_senderInConversationRule_requiresBoth() {
        val r = rule(conversationId = "c1", senderName = "Alex")
        assertTrue(matches(r, info(conversationId = "c1", senderName = "Alex")))
        assertFalse(matches(r, info(conversationId = "c2", senderName = "Alex")))
        assertFalse(matches(r, info(conversationId = "c1", senderName = "Sam")))
    }

    @Test
    fun matches_senderNameIsCaseSensitive() {
        assertFalse(matches(rule(senderName = "Alex"), info(senderName = "alex")))
    }

    //findWinner

    @Test
    fun findWinner_noRules_returnsNull() {
        assertNull(findWinner(emptyList(), info(), 1_000L))
    }

    @Test
    fun findWinner_noMatchingRule_returnsNull() {
        val rules = listOf(rule(senderName = "Alex"))
        assertNull(findWinner(rules, info(senderName = "Sam"), 1_000L))
    }

    @Test
    fun findWinner_ruleForOtherApp_isIgnored() {
        val rules = listOf(rule(packageName = "com.other.app"))
        assertNull(findWinner(rules, info(), 1_000L))
    }

    @Test
    fun findWinner_singleMatchingRule_isReturned() {
        val r = rule()
        assertEquals(r, findWinner(listOf(r), info(), 1_000L))
    }

    @Test
    fun findWinner_moreSpecificRuleWins() {
        val appRule = throttleRule()
        val senderRule = rule(senderName = "Alex")
        val winner = findWinner(listOf(appRule, senderRule), info(senderName = "Alex"), 1_000L)
        assertEquals(senderRule, winner)
    }

    @Test
    fun findWinner_orderOfRulesDoesNotMatter() {
        val appRule = throttleRule()
        val senderRule = rule(senderName = "Alex")
        val n = info(senderName = "Alex")
        assertEquals(
            findWinner(listOf(appRule, senderRule), n, 1_000L),
            findWinner(listOf(senderRule, appRule), n, 1_000L)
        )
    }

    @Test
    fun findWinner_allowRuleOverridesBroaderMute() {
        val appMute = rule()
        val senderAllow = rule(action = Action.ALLOW, senderName = "Alex")
        val winner = findWinner(listOf(appMute, senderAllow), info(senderName = "Alex"), 1_000L)
        assertEquals(Action.ALLOW, winner?.action)
    }

    @Test
    fun findWinner_muteOnSenderOverridesBroaderThrottle() {
        val appThrottle = throttleRule()
        val senderMute = rule(senderName = "Alex")
        val winner = findWinner(listOf(appThrottle, senderMute), info(senderName = "Alex"), 1_000L)
        assertEquals(Action.MUTE, winner?.action)
    }

    @Test
    fun findWinner_otherSendersFallBackToBroaderRule() {
        val appMute = rule()
        val senderAllow = rule(action = Action.ALLOW, senderName = "Alex")
        val winner = findWinner(listOf(appMute, senderAllow), info(senderName = "Sam"), 1_000L)
        assertEquals(Action.MUTE, winner?.action)
    }

    @Test
    fun findWinner_disabledRuleIsIgnored() {
        val disabled = rule(enabled = false)
        assertNull(findWinner(listOf(disabled), info(), 1_000L))
    }

    @Test
    fun findWinner_disabledSpecificRuleFallsBackToBroaderRule() {
        val appThrottle = throttleRule()
        val disabledSender = rule(senderName = "Alex", enabled = false)
        val winner = findWinner(listOf(appThrottle, disabledSender), info(senderName = "Alex"), 1_000L)
        assertEquals(Action.THROTTLE, winner?.action)
    }

    @Test
    fun findWinner_expiredRuleIsIgnored() {
        val expired = rule(expiresAt = 500L)
        assertNull(findWinner(listOf(expired), info(), 1_000L))
    }

    @Test
    fun findWinner_notYetExpiredRuleIsActive() {
        val timed = rule(expiresAt = 500L)
        assertNotNull(findWinner(listOf(timed), info(), 100L))
    }

    @Test
    fun findWinner_ruleWithNoExpiryNeverExpires() {
        val forever = rule(expiresAt = null)
        assertNotNull(findWinner(listOf(forever), info(), Long.MAX_VALUE))
    }

    @Test
    fun findWinner_expiredSpecificRuleFallsBackToBroaderRule() {
        val appThrottle = throttleRule()
        val expiredSenderMute = rule(senderName = "Alex", expiresAt = 500L)
        val winner = findWinner(listOf(appThrottle, expiredSenderMute), info(senderName = "Alex"), 1_000L)
        assertEquals(Action.THROTTLE, winner?.action)
    }

    @Test
    fun findWinner_expiredAllowRuleStopsExemptingSender() {
        val appMute = rule()
        val expiredAllow = rule(action = Action.ALLOW, senderName = "Alex", expiresAt = 500L)
        val winner = findWinner(listOf(appMute, expiredAllow), info(senderName = "Alex"), 1_000L)
        assertEquals(Action.MUTE, winner?.action)
    }

    //Rule Validation

    @Test
    fun throttle_withoutInterval_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.THROTTLE, overflowMode = OverflowMode.DROP)
        }
    }

    @Test
    fun throttle_withoutOverflowMode_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.THROTTLE, intervalMs = 60_000L)
        }
    }

    @Test
    fun throttle_withExpiry_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(
                action = Action.THROTTLE,
                intervalMs = 60_000L,
                overflowMode = OverflowMode.DROP,
                expiresAt = 5_000L
            )
        }
    }

    @Test
    fun mute_withInterval_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.MUTE, intervalMs = 60_000L)
        }
    }

    @Test
    fun mute_withOverflowMode_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.MUTE, overflowMode = OverflowMode.SUMMARIZE)
        }
    }

    @Test
    fun allow_withInterval_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.ALLOW, intervalMs = 60_000L)
        }
    }

    @Test
    fun allow_withOverflowMode_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.ALLOW, overflowMode = OverflowMode.DROP)
        }
    }

    @Test
    fun validRules_areAccepted() {
        rule(action = Action.MUTE)
        rule(action = Action.ALLOW)
        rule(action = Action.THROTTLE, intervalMs = 60_000L, overflowMode = OverflowMode.DROP)
        rule(action = Action.THROTTLE, intervalMs = 10_000L, overflowMode = OverflowMode.SUMMARIZE)
        rule(action = Action.MUTE, expiresAt = 5_000L)
        rule(action = Action.ALLOW, expiresAt = 5_000L)
    }

    @Test
    fun mute_withExpiryButNoDuration_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.MUTE, expiresAt = 5_000L, durationMs = null)
        }
    }

    @Test
    fun mute_withDurationButNoExpiry_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.MUTE, expiresAt = null, durationMs = 3_600_000L)
        }
    }

    @Test
    fun allow_withExpiryButNoDuration_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            rule(action = Action.ALLOW, expiresAt = 5_000L, durationMs = null)
        }
    }

    //Scope Keys

    @Test
    fun scopeKey_sameScope_sameKey() {
        val a = rule(conversationId = "c1", senderName = "Alex")
        val b = rule(action = Action.ALLOW, conversationId = "c1", senderName = "Alex")
        assertEquals(a.scopeKey, b.scopeKey)
    }

    @Test
    fun scopeKey_differentSender_differentKey() {
        assertNotEquals(rule(senderName = "Alex").scopeKey, rule(senderName = "Sam").scopeKey)
    }

    @Test
    fun scopeKey_differentApp_differentKey() {
        assertNotEquals(rule(packageName = "com.a").scopeKey, rule(packageName = "com.b").scopeKey)
    }

    @Test
    fun scopeKey_nullAndMissingFieldsAreDistinguishedByPosition() {
        assertNotEquals(rule(senderName = "x").scopeKey, rule(conversationId = "x").scopeKey)
    }

    @Test
    fun buildScopeKey_treatsNullAsEmpty() {
        assertEquals("com.whatsapp|||", buildScopeKey("com.whatsapp", null, null, null))
    }

    @Test
    fun staleCopy_withChangedScopeButOldKey_isRejected() {
        val original = rule(senderName = "Alex")
        assertThrows(IllegalArgumentException::class.java) {
            original.copy(senderName = "Sam")
        }
    }

    //Seen Sources

    @Test
    fun seenKey_sameSource_sameKey() {
        assertEquals(
            buildSeenKey(pkg, "c1", "Alex"),
            buildSeenKey(pkg, "c1", "Alex")
        )
    }

    @Test
    fun seenKey_differentSender_differentKey() {
        assertNotEquals(buildSeenKey(pkg, "c1", "Alex"), buildSeenKey(pkg, "c1", "Sam"))
    }

    @Test
    fun seenKey_senderAndConversationDoNotCollide() {
        assertNotEquals(buildSeenKey(pkg, null, "x"), buildSeenKey(pkg, "x", null))
    }

    //formatDuration

    @Test
    fun formatDuration_zero_isEmpty() {
        assertEquals("", formatDuration(0L))
    }

    @Test
    fun formatDuration_seconds() {
        assertEquals("30 sec", formatDuration(30_000L))
    }

    @Test
    fun formatDuration_minutesAndSeconds() {
        assertEquals("1 min 30 sec", formatDuration(90_000L))
    }

    @Test
    fun formatDuration_wholeHour() {
        assertEquals("1 hr", formatDuration(3_600_000L))
    }

    @Test
    fun formatDuration_hoursMinutesSeconds() {
        assertEquals("2 hr 5 min 10 sec", formatDuration(2 * 3_600_000L + 5 * 60_000L + 10_000L))
    }

    @Test
    fun formatDuration_roundsDownPartialSeconds() {
        assertEquals("1 sec", formatDuration(1_999L))
    }

    //isExpired

    @Test
    fun isExpired_noExpiry_isNeverExpired() {
        assertFalse(isExpired(rule(expiresAt = null), Long.MAX_VALUE))
    }

    @Test
    fun isExpired_beforeExpiry_isFalse() {
        assertFalse(isExpired(rule(expiresAt = 1_000L), 999L))
    }

    @Test
    fun isExpired_atOrAfterExpiry_isTrue() {
        assertTrue(isExpired(rule(expiresAt = 1_000L), 1_000L))
        assertTrue(isExpired(rule(expiresAt = 1_000L), 2_000L))
    }
}
