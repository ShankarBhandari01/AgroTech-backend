CREATE TABLE "farmer_ml_profiles" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"farmer_id" uuid NOT NULL,
	"household_size" integer DEFAULT 0 NOT NULL,
	"household_max_education" integer DEFAULT 0 NOT NULL,
	"head_gender" integer DEFAULT 0 NOT NULL,
	"has_extension_access" boolean DEFAULT false NOT NULL,
	"received_assistance" boolean DEFAULT false NOT NULL,
	"used_fertilizer" boolean DEFAULT false NOT NULL,
	"received_credit" boolean DEFAULT false NOT NULL,
	"has_veterinary_access" boolean DEFAULT false NOT NULL,
	"asset_score" real DEFAULT 0 NOT NULL,
	"dependency_ratio" real DEFAULT 0 NOT NULL,
	"digital_access_score" real DEFAULT 0 NOT NULL,
	"market_access_score" real DEFAULT 0 NOT NULL,
	"yield_value" real DEFAULT 0 NOT NULL,
	"postharvest_activity_score" real DEFAULT 0 NOT NULL,
	"crop_loss_risk_score" real DEFAULT 0 NOT NULL,
	"metadata" jsonb DEFAULT '{}'::jsonb,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL,
	CONSTRAINT "farmer_ml_profiles_farmer_id_unique" UNIQUE("farmer_id")
);
--> statement-breakpoint
CREATE TABLE "farmer_predictions" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"farmer_id" uuid NOT NULL,
	"model_version" varchar(50) NOT NULL,
	"status" varchar(50) DEFAULT 'queued',
	"input" jsonb NOT NULL,
	"result" jsonb,
	"confidence" real,
	"created_at" timestamp DEFAULT now() NOT NULL
);
--> statement-breakpoint
ALTER TABLE "farmer_ml_profiles" ADD CONSTRAINT "farmer_ml_profiles_farmer_id_farmers_id_fk" FOREIGN KEY ("farmer_id") REFERENCES "public"."farmers"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "farmer_predictions" ADD CONSTRAINT "farmer_predictions_farmer_id_farmers_id_fk" FOREIGN KEY ("farmer_id") REFERENCES "public"."farmers"("id") ON DELETE no action ON UPDATE no action;