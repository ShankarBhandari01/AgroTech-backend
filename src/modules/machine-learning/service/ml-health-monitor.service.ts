import { Injectable, OnModuleInit, OnModuleDestroy } from '@nestjs/common';
import { EventEmitter2 } from '@nestjs/event-emitter';
import { MLService } from '../../../integrations/ML/ML.client';
import { LoggerService } from '../../../infrastructure/logger/logger.service';

export interface MLHealthStatus {
  available: boolean;
  reason: string;
}

@Injectable()
export class MLHealthMonitor implements OnModuleInit, OnModuleDestroy {
  private intervalId?: any;
  private isAvailable = true;
  private currentReason = 'ML Service initializing';

  constructor(
    private readonly mlService: MLService,
    private readonly eventEmitter: EventEmitter2,
    private readonly logger: LoggerService,
  ) {}

  async onModuleInit() {
    // Check initial health
    await this.checkHealth();
    
    // Check every 20 seconds in background
    this.intervalId = setInterval(() => this.checkHealth(), 20000);
  }

  onModuleDestroy() {
    if (this.intervalId) {
      clearInterval(this.intervalId);
    }
  }

  async checkHealth() {
    let available = true;
    let reason = 'ML Service online';

    try {
      // If Circuit Breaker is OPEN, we already know the service is down
      const breakerState = this.mlService.getCircuitBreakerState();
      if (breakerState === 'OPEN') {
        available = false;
        reason = 'ML Service temporarily overloaded (Circuit Breaker active)';
      } else {
        //  Otherwise query downstream endpoint
        await this.mlService.healthCheck();
      }
    } catch (error: any) {
      available = false;
      reason = `ML Service offline: ${error.message || 'Connection failed'}`;
    }

    const changed = this.isAvailable !== available || this.currentReason !== reason;
    this.isAvailable = available;
    this.currentReason = reason;

    if (changed) {
      this.logger.warn(`ML Service Health Status Changed: ${available ? 'ONLINE' : 'OFFLINE'} (${reason})`);
    }

    // Always emit the event so clients joining can receive it
    this.eventEmitter.emit('ml.health.status', {
      available,
      reason,
    });
  }

  isMLAvailable(): boolean {
    return this.isAvailable;
  }

  getMLStatus(): MLHealthStatus {
    return {
      available: this.isAvailable,
      reason: this.currentReason,
    };
  }
}
