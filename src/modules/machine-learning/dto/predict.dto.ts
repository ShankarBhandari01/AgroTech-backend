import { Type } from 'class-transformer';
import { IsOptional, IsString } from 'class-validator';
import { ApiProperty } from '@nestjs/swagger';

export class PredictDto {
  @Type(() => String)
  @ApiProperty()
  @IsString()
  farmerId: string;

  @Type(() => String)
  @ApiProperty({ required: false })
  @IsString()
  @IsOptional()
  modelName?: string;

  @Type(() => String)
  @ApiProperty({ required: false })
  @IsString()
  @IsOptional()
  modelAlias?: string;

  constructor(farmerId: string, modelName?: string, modelAlias?: string) {
    this.farmerId = farmerId;
    this.modelName = modelName;
    this.modelAlias = modelAlias;
  }
}
