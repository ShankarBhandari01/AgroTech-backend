CREATE TABLE "modules" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"name" varchar(100) NOT NULL,
	"description" varchar(255),
	"tenant_id" uuid NOT NULL,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "tenant_settings" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"tenant_id" uuid NOT NULL,
	"organization_name" text DEFAULT 'Acme AgriTech Corp' NOT NULL,
	"support_email" text DEFAULT 'support@example.com' NOT NULL,
	"timezone" text DEFAULT 'UTC' NOT NULL,
	"min_risk_score" integer DEFAULT 0 NOT NULL,
	"ndvi_drought_threshold" real DEFAULT 0.3 NOT NULL,
	"rainfall_deficit_threshold" real DEFAULT 20 NOT NULL,
	"pest_pressure_alert_level" real DEFAULT 0.5 NOT NULL,
	"auto_escalate_after_hrs" integer DEFAULT 24 NOT NULL,
	"sms_alerts_enabled" boolean DEFAULT true NOT NULL,
	"email_digest_enabled" boolean DEFAULT true NOT NULL,
	"critical_push_enabled" boolean DEFAULT true NOT NULL,
	"weekly_report_enabled" boolean DEFAULT true NOT NULL,
	"cc_alert_emails" text DEFAULT '' NOT NULL,
	"require_2fa" boolean DEFAULT false NOT NULL,
	"session_timeout_mins" integer DEFAULT 60 NOT NULL,
	"audit_logging_enabled" boolean DEFAULT true NOT NULL,
	"primary_satellite_provider" text DEFAULT 'Sentinel-2' NOT NULL,
	"icpac_weather_api_enabled" boolean DEFAULT true NOT NULL,
	"iot_sensor_network_enabled" boolean DEFAULT false NOT NULL,
	"kobo_collect_webhook_enabled" boolean DEFAULT false NOT NULL,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL,
	CONSTRAINT "tenant_settings_tenant_id_unique" UNIQUE("tenant_id")
);
--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "region_id" uuid;--> statement-breakpoint
ALTER TABLE "modules" ADD CONSTRAINT "modules_tenant_id_tenants_id_fk" FOREIGN KEY ("tenant_id") REFERENCES "public"."tenants"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "tenant_settings" ADD CONSTRAINT "tenant_settings_tenant_id_tenants_id_fk" FOREIGN KEY ("tenant_id") REFERENCES "public"."tenants"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD CONSTRAINT "farmer_profiles_region_id_regions_id_fk" FOREIGN KEY ("region_id") REFERENCES "public"."regions"("id") ON DELETE no action ON UPDATE no action;