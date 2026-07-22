DO $$ BEGIN
 CREATE TYPE "public"."tenant_type" AS ENUM('PLATFORM', 'GOVERNMENT', 'NGO', 'COMPANY', 'COOPERATIVE');
EXCEPTION
 WHEN duplicate_object THEN null;
END $$;--> statement-breakpoint
DROP INDEX "idx_tenants_slug";--> statement-breakpoint
ALTER TABLE "tenants" ADD COLUMN "type" "tenant_type" DEFAULT 'COMPANY' NOT NULL;--> statement-breakpoint
ALTER TABLE "tenants" ADD COLUMN "updated_at" timestamp DEFAULT now() NOT NULL;