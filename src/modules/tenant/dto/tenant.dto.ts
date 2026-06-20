import { IsNotEmpty, IsString } from 'class-validator';
export class TenantDTO {
  @IsNotEmpty()
  @IsString()
  name!: string;

  // might need to add more fields in the futures
}
