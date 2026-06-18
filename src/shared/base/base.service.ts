import { Injectable } from "@nestjs/common";
import { LoggerService } from "../../infrastructure/logger/logger.service";

@Injectable()
export class BaseService {
constructor(
  readonly logger: LoggerService,
) {
  
}
}