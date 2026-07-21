CREATE TABLE "crop_health" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"region_id" uuid NOT NULL,
	"crop_id" uuid NOT NULL,
	"ndvi_score" real NOT NULL,
	"pest_pressure" real NOT NULL,
	"disease_incidence" real NOT NULL,
	"yield_forecast_pct" real NOT NULL,
	"stage" varchar(50) NOT NULL,
	"created_at" timestamp DEFAULT now() NOT NULL,
	"updated_at" timestamp DEFAULT now() NOT NULL
);
--> statement-breakpoint
ALTER TABLE "tenant_settings" ADD COLUMN "auto_approve_farmers" boolean DEFAULT false NOT NULL;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "nin" varchar(50);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "gender" varchar(20);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "date_of_birth" timestamp;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "household_size" integer;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "dependents" integer;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "education_level" varchar(100);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "land_tenure" varchar(100);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "farm_photo" varchar(255);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "crops" jsonb;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "income_band" varchar(100);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "shocks_experienced" jsonb;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "support_received" varchar(255);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "market_access" varchar(255);--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "distance_to_market" real;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "vulnerability_score" real;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "verification_status" varchar(50) DEFAULT 'PENDING' NOT NULL;--> statement-breakpoint
ALTER TABLE "farmer_profiles" ADD COLUMN "rejection_reason" text;--> statement-breakpoint
ALTER TABLE "crop_health" ADD CONSTRAINT "crop_health_region_id_regions_id_fk" FOREIGN KEY ("region_id") REFERENCES "public"."regions"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "crop_health" ADD CONSTRAINT "crop_health_crop_id_crops_id_fk" FOREIGN KEY ("crop_id") REFERENCES "public"."crops"("id") ON DELETE cascade ON UPDATE no action;