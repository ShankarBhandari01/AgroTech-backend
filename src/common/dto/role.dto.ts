import { IsNotEmpty, IsString } from 'class-validator';
export class RoleDto {
  @IsNotEmpty()
  tenantId!: string;

  @IsNotEmpty()
  @IsString()
  name!: string;

  @IsNotEmpty()
  @IsString()
  description!: string;
}
