package com.farmerxential.agri.core.notifications

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant

/**
 * Renders an event into the body for one channel. Kotlin string templates, not a templating engine:
 * there are four templates, and a `when` over a sealed type is checked by the compiler while a
 * `.ftl` file is checked by a customer receiving a blank space.
 *
 * Plain text, no HTML. Nothing here needs layout, and plain-text mail from a young sending domain
 * lands in the inbox rather than the promotions tab.
 *
 * The SMS variants are separate and deliberately terse — an SMS segment is 160 characters and every
 * extra one is billed, so these are not the email body wrapped differently.
 */
@Component
class NotificationTemplates(
    @Value("\${app.frontend-base-url:http://localhost:3000}") private val frontendBaseUrl: String
) {

    fun render(event: NotificationEvent, channel: NotificationChannelType): RenderedMessage =
        when (event) {
            is UserInvited -> renderUserInvited(event, channel)
            is PasswordResetRequested -> renderPasswordReset(event, channel)
            // Inbox-only events never reach this outbox dispatcher (see NotificationDispatcher);
            // this branch exists only to keep the `when` exhaustive.
            is FarmerPendingReview, is HighRiskFarmerDetected ->
                RenderedMessage(subject = event.inboxTitle, body = event.inboxBody)
        }

    private fun renderUserInvited(event: UserInvited, channel: NotificationChannelType): RenderedMessage {
        val link = activationLink(event.activationToken)
        val validFor = humanValidity(event.expiresAt)
        return when (channel) {
            NotificationChannelType.EMAIL -> RenderedMessage(
                subject = "Activate your ${event.organizationName} account",
                body = """
                    Hello ${event.firstName},

                    An account has been created for you on ${event.organizationName}.

                    Set your password to activate it:
                    $link

                    This link works once and expires in $validFor.

                    If you were not expecting this, you can ignore this message — the account
                    cannot be used until the link is opened.
                """.trimIndent()
            )

            NotificationChannelType.SMS -> RenderedMessage(
                subject = null,
                // Name and preamble dropped on purpose: the recipient knows who they are, and the
                // link is the only part that does any work.
                body = "Activate your ${event.organizationName} account (expires in $validFor): $link"
            )

            NotificationChannelType.WEBSOCKET -> RenderedMessage(
                subject = "Account created",
                // Never the link. A websocket message goes to whoever is connected for the tenant,
                // which is not the person being invited.
                body = "An account was created for ${event.firstName}.",
                data = mapOf("eventType" to "USER_INVITED", "userId" to event.userId.toString())
            )
        }
    }

    private fun renderPasswordReset(event: PasswordResetRequested, channel: NotificationChannelType): RenderedMessage {
        val link = "$frontendBaseUrl/activate?token=${event.resetToken}&purpose=reset"
        val validFor = humanValidity(event.expiresAt)
        return when (channel) {
            NotificationChannelType.EMAIL -> RenderedMessage(
                subject = "Reset your password",
                body = """
                    Hello ${event.firstName},

                    A password reset was requested for your account.

                    Choose a new password:
                    $link

                    This link works once and expires in $validFor.

                    If you did not request this, ignore this message and your current password
                    will keep working.
                """.trimIndent()
            )

            NotificationChannelType.SMS -> RenderedMessage(
                subject = null,
                body = "Reset your password (expires in $validFor): $link"
            )

            NotificationChannelType.WEBSOCKET -> RenderedMessage(
                subject = "Password reset requested",
                body = "A password reset link was sent to ${event.firstName}.",
                data = mapOf("eventType" to "PASSWORD_RESET", "userId" to event.userId.toString())
            )
        }
    }

    private fun activationLink(token: String) = "$frontendBaseUrl/activate?token=$token"

    /**
     * "72 hours" / "45 minutes" — rendered from the actual expiry rather than hardcoded, so changing
     * the token lifetime cannot leave the message contradicting the system.
     */
    private fun humanValidity(expiresAt: Instant): String {
        val minutes = Duration.between(Instant.now(), expiresAt).toMinutes().coerceAtLeast(1)
        return when {
            minutes >= 120 -> "${minutes / 60} hours"
            minutes >= 60 -> "1 hour"
            else -> "$minutes minutes"
        }
    }
}
