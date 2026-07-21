import { IsNotEmpty, IsOptional } from 'class-validator';

export class CreatePermissionDto {
  @IsNotEmpty()
  name!: string;

  @IsOptional()
  description?: string;
}

export class CreateRoleDto {
  @IsNotEmpty()
  name!: string;

  @IsOptional()
  description?: string;
}

export class CreateModuleDto {
  @IsNotEmpty()
  name!: string;

  @IsOptional()
  description?: string;
}
