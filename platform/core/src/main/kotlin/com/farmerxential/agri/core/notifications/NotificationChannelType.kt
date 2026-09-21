package com.farmerxential.agri.core.notifications

/**
 * A transport that hands a message to an EXTERNAL provider which can fail transiently — which is
 * what the outbox around it exists for: claim, send, retry with backoff, give up loudly.
 *
 * WEBSOCKET is deliberately absent. It was declared here and never implemented, because a socket
 * push has no provider and nothing to retry against: if nobody is connected, sending again in
 * thirty seconds is not more correct, only later. Realtime is a sink on the dispatcher
 * (NotificationEvent.realtimePayload), not a channel, and the inbox row is what makes a missed
 * push recoverable. Do not add it back.
 */
enum class NotificationChannelType { EMAIL, SMS }
