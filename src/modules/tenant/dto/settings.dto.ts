import {
  IsOptional,
  IsString,
  IsInt,
  IsNumber,
  IsBoolean,
} from 'class-validator';

export class UpdateTenantSettingsDto {
  @IsOptional()
  @IsString()
  organizationName?: string;

  @IsOptional()
  @IsString()
  supportEmail?: string;

  @IsOptional()
  @IsString()
  timezone?: string;

  @IsOptional()
  @IsInt()
  minRiskScore?: number;

  @IsOptional()
  @IsNumber()
  ndviDroughtThreshold?: number;

  @IsOptional()
  @IsNumber()
  rainfallDeficitThreshold?: number;

  @IsOptional()
  @IsNumber()
  pestPressureAlertLevel?: number;

  @IsOptional()
  @IsInt()
  autoEscalateAfterHrs?: number;

  @IsOptional()
  @IsBoolean()
  smsAlertsEnabled?: boolean;

  @IsOptional()
  @IsBoolean()
  emailDigestEnabled?: boolean;

  @IsOptional()
  @IsBoolean()
  criticalPushEnabled?: boolean;

  @IsOptional()
  @IsBoolean()
  weeklyReportEnabled?: boolean;

  @IsOptional()
  @IsString()
  ccAlertEmails?: string;

  @IsOptional()
  @IsBoolean()
  require2Fa?: boolean;

  @IsOptional()
  @IsInt()
  sessionTimeoutMins?: number;

  @IsOptional()
  @IsBoolean()
  auditLoggingEnabled?: boolean;

  @IsOptional()
  @IsString()
  primarySatelliteProvider?: string;

  @IsOptional()
  @IsBoolean()
  icpacWeatherApiEnabled?: boolean;

  @IsOptional()
  @IsBoolean()
  iotSensorNetworkEnabled?: boolean;

  @IsOptional()
  @IsBoolean()
  koboCollectWebhookEnabled?: boolean;

  @IsOptional()
  @IsInt()
  highRiskThreshold?: number;

  @IsOptional()
  @IsBoolean()
  autoApproveFarmers?: boolean;
}
