import { IsNotEmpty, IsOptional, IsString } from 'class-validator';

export class CreateFarmerDto {

  @IsNotEmpty()
  @IsString()
  location!: string;

  @IsNotEmpty()
  @IsString()
  farmSize!: string;

  @IsNotEmpty()
  @IsString()
  state!: string;

  @IsNotEmpty()
  @IsString()
  lga!: string;

  @IsOptional()
  profilePicture?: string; 

  @IsOptional()
  crops?: string[];

  // Identity
  @IsOptional()
  @IsString()
  nin?: string;

  @IsOptional()
  @IsString()
  gender?: string;

  @IsOptional()
  dateOfBirth?: Date;

  // Household
  @IsOptional()
  householdSize?: number;

  @IsOptional()
  dependents?: number;

  @IsOptional()
  @IsString()
  educationLevel?: string;

  // Farm
  @IsOptional()
  @IsString()
  landTenure?: string;

  @IsOptional()
  @IsString()
  farmPhoto?: string;

  // Vulnerability
  @IsOptional()
  @IsString()
  incomeBand?: string;

  @IsOptional()
  shocksExperienced?: any;

  @IsOptional()
  @IsString()
  supportReceived?: string;

  @IsOptional()
  @IsString()
  marketAccess?: string;

  @IsOptional()
  distanceToMarket?: number;

  @IsOptional()
  vulnerabilityScore?: number;
  
  @IsOptional()
  @IsString()
  verificationStatus?: string;
}
