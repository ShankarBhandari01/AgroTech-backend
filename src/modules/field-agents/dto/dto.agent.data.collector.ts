import { IsEmail, IsNotEmpty } from 'class-validator';

export class DataCollectorDto {
  id!: string;
  @IsNotEmpty()
  name!: string;
  @IsNotEmpty()
  @IsEmail()
  email!: string;
  @IsNotEmpty()
  phoneNumber!: string;
  @IsNotEmpty()
  address!: string;
  @IsNotEmpty()
  region!: string;
  assignedFarmers!: string[];
}
