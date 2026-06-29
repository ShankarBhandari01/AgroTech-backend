import { IsNotEmpty, IsString } from 'class-validator';
export class PermissionDto {
  @IsNotEmpty()
  @IsString()
  name!: string;

  @IsNotEmpty()
  @IsString()
  description!: string;
}

export type PermissionDTO = {
  id: string;
  name: string;
  description: string;
};
