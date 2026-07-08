import {
  IsEmail,
  IsString,
  IsNotEmpty,
  IsOptional,
  IsBoolean,
} from 'class-validator';
import { Transform } from 'class-transformer';
export class LoginDto {


  

  @IsEmail()
  @IsString()
  email!: string;

  @IsString()
  @IsNotEmpty()
  @Transform(({ value }) => value.trim())
  password!: string;

  @IsOptional()
  @IsBoolean()
  remember?: boolean;
}
