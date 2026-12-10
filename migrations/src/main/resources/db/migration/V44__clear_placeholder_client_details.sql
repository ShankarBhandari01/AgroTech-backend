-- The sign-in path used to write the literal strings 'Unknown IP' and 'Unknown Device' whenever the
-- caller's address or user agent could not be resolved. Both went straight into columns that mean
-- "the address the caller connected from" and "the user agent the caller sent" — so a sign-in
-- record asserted something specific, plausible and untrue, and the activity panel rendered it as
-- though it were a real address.
--
-- The address was never a missing header, either: it was the loopback socket the proxy connects
-- from, resolving to null (see ClientIpResolver). So these rows are not "an address we could not
-- identify" — they are an address that was never looked for correctly in the first place.
--
-- Callers now write NULL, which is how a column says it does not know. This clears the placeholders
-- already stored so history reads the same way as anything written from here on.

UPDATE user_activity_logs SET ip_address = NULL WHERE ip_address = 'Unknown IP';
UPDATE user_activity_logs SET user_agent = NULL WHERE user_agent = 'Unknown Device';

-- Device sessions were fed by the same two placeholders, through LoginMeta.
UPDATE user_sessions SET ip_address = NULL WHERE ip_address = 'Unknown IP';
UPDATE user_sessions SET user_agent = NULL WHERE user_agent = 'Unknown Device';
