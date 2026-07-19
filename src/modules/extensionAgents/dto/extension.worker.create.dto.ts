import { IsNotEmpty, IsString } from 'class-validator';
export class CreateExtensionWorkerDto {
  @IsNotEmpty()
  @IsString()
  regionId!: string;

  @IsNotEmpty()
  @IsString()
  active_cases!: number;
}
