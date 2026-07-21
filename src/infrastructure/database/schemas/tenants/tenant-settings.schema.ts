import {
  pgTable,
  uuid,
  timestamp,
  text,
  integer,
  real,
  boolean,
} from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';
import { tenants } from './tenant.schema';

export const tenantSettings = pgTable('tenant_settings', {
  id: uuid('id').defaultRandom().primaryKey(),
  tenantId: uuid('tenant_id')
    .notNull()
    .unique()
    .references(() => tenants.id, { onDelete: 'cascade' }),
  organizationName: text('organization_name').default('Acme AgriTech Corp').notNull(),
  supportEmail: text('support_email').default('support@example.com').notNull(),
  timezone: text('timezone').default('UTC').notNull(),
  minRiskScore: integer('min_risk_score').default(0).notNull(),
  highRiskThreshold: integer('high_risk_threshold').default(70).notNull(),
  ndviDroughtThreshold: real('ndvi_drought_threshold').default(0.3).notNull(),
  rainfallDeficitThreshold: real('rainfall_deficit_threshold').default(20.0).notNull(),
  pestPressureAlertLevel: real('pest_pressure_alert_level').default(0.5).notNull(),
  autoEscalateAfterHrs: integer('auto_escalate_after_hrs').default(24).notNull(),
  smsAlertsEnabled: boolean('sms_alerts_enabled').default(true).notNull(),
  emailDigestEnabled: boolean('email_digest_enabled').default(true).notNull(),
  criticalPushEnabled: boolean('critical_push_enabled').default(true).notNull(),
  weeklyReportEnabled: boolean('weekly_report_enabled').default(true).notNull(),
  ccAlertEmails: text('cc_alert_emails').default('').notNull(),
  require2Fa: boolean('require_2fa').default(false).notNull(),
  sessionTimeoutMins: integer('session_timeout_mins').default(60).notNull(),
  auditLoggingEnabled: boolean('audit_logging_enabled').default(true).notNull(),
  primarySatelliteProvider: text('primary_satellite_provider').default('Sentinel-2').notNull(),
  icpacWeatherApiEnabled: boolean('icpac_weather_api_enabled').default(true).notNull(),
  iotSensorNetworkEnabled: boolean('iot_sensor_network_enabled').default(false).notNull(),
  koboCollectWebhookEnabled: boolean('kobo_collect_webhook_enabled').default(false).notNull(),
  autoApproveFarmers: boolean('auto_approve_farmers').default(false).notNull(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const tenantSettingsRelations = relations(tenantSettings, ({ one }) => ({
  tenant: one(tenants, {
    fields: [tenantSettings.tenantId],
    references: [tenants.id],
  }),
}));
