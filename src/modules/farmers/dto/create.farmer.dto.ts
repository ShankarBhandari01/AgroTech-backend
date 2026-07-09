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

  @IsString()
  status?: string;

  @IsOptional()
  profilePicture?: string; 

}
