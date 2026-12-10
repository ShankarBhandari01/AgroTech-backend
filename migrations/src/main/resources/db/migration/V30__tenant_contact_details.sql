-- An organisation's own contact details: who to reach, and where it operates.
--
-- `email` becomes the REPLY-TO on mail sent on the organisation's behalf, and the address shown to
-- their own people. It is deliberately NOT the envelope sender: mail can only be sent from a domain
-- whose DKIM/SPF records are published in the sending account, so putting a tenant's own address in
-- the From header would be rejected by the provider, and — if it ever got through — would fail SPF
-- at the recipient and land in spam. See NotificationTemplates / EmailNotificationChannel.
--
-- Both nullable: every existing tenant predates these columns, and an organisation that has not
-- filled them in must keep working rather than be blocked at login.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS email    TEXT;
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS location TEXT;

-- Case-insensitive, because an email address's domain part is case-insensitive and nobody types
-- their own address consistently. Not UNIQUE: two organisations legitimately share a contact
-- address (a group with one back office), and a unique index would block the second signup with an
-- error nobody could act on.
CREATE INDEX IF NOT EXISTS idx_tenants_email ON tenants (lower(email)) WHERE email IS NOT NULL;

-- Seed the platform's own contact address. Only where it is still unset, so re-running or a later
-- change through the admin UI is never overwritten by the migration.
UPDATE tenants
   SET email = 'contact@lalishank.com'
 WHERE type = 'PLATFORM' AND email IS NULL;

-- Sender identity is rendered WITH the body and must be stored with it. The sweeper retries from
-- this row, so headers rebuilt from live tenant data would let an edit between attempts change the
-- From name or Reply-To of a message already partly delivered — the same reason the body itself is
-- frozen at dispatch rather than re-rendered.
ALTER TABLE notification_outbox ADD COLUMN IF NOT EXISTS from_name TEXT;
ALTER TABLE notification_outbox ADD COLUMN IF NOT EXISTS reply_to  TEXT;
