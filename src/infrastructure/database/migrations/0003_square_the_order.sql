CREATE TABLE "farmers_ml_profiles" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"farmer_id" uuid NOT NULL,
	"household_size" integer DEFAULT 0 NOT NULL,
	"household_max_education" integer DEFAULT 0 NOT NULL,
	"head_gender" integer DEFAULT 0 NOT NULL,
	"dependency_ratio" real DEFAULT 0 NOT NULL,
	"farming_experience_years" integer DEFAULT 0 NOT NULL,
	"has_extension_access" boolean DEFAULT false NOT NULL,
	"received_assistance" boolean DEFAULT false NOT NULL,
	"used_fertilizer" boolean DEFAULT false NOT NULL,
	"received_credit" boolean DEFAULT false NOT NULL,
	"has_veterinary_access" boolean DEFAULT false NOT NULL,
	"asset_score" real DEFAULT 0 NOT NULL,
	"digital_access_score" real DEFAULT 0 NOT NULL,
	"market_access_score" real DEFAULT 0 NOT NULL,
	"transport_cost" real DEFAULT 0 NOT NULL,
	"yield_value" real DEFAULT 0 NOT NULL,
	"postharvest_activity_score" real DEFAULT 0 NOT NULL,
	"shock_level" integer DEFAULT 0 NOT NULL,
	"livestock_units" integer DEFAULT 0 NOT NULL,
	"metadata" jsonb DEFAULT '{}'::jsonb,
	"survey_version" integer DEFAULT 1 NOT NULL,
	"last_surveyed_at" timestamp,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL,
	CONSTRAINT "farmers_ml_profiles_farmer_id_unique" UNIQUE("farmer_id")
);
--> statement-breakpoint
DROP TABLE "farmer_ml_profiles" CASCADE;--> statement-breakpoint
ALTER TABLE "farmers" ADD COLUMN "latitude" real;--> statement-breakpoint
ALTER TABLE "farmers" ADD COLUMN "longitude" real;--> statement-breakpoint
ALTER TABLE "farmers_ml_profiles" ADD CONSTRAINT "farmers_ml_profiles_farmer_id_farmers_id_fk" FOREIGN KEY ("farmer_id") REFERENCES "public"."farmers"("id") ON DELETE cascade ON UPDATE no action;