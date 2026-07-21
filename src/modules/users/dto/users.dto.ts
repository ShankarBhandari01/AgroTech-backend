import { IsNotEmpty, IsEnum } from 'class-validator';
import { PartialType } from '@nestjs/swagger';
import { RegisterDto } from '../../../common/dto/register.dto';

export class AdminUpdateUserDto extends PartialType(RegisterDto) {}

export class AdminUpdateUserStatusDto {
  @IsNotEmpty()
  @IsEnum(['active', 'disabled'])
  status!: 'active' | 'disabled';
}
