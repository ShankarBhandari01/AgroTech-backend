import {
  WebSocketGateway,
  WebSocketServer,
  OnGatewayConnection,
  OnGatewayDisconnect,
  SubscribeMessage,
  MessageBody,
  ConnectedSocket,
} from '@nestjs/websockets';
import { Server, Socket } from 'socket.io';
import { OnEvent } from '@nestjs/event-emitter';
import { PredictionEvents } from '../../common/events/prediction.events';
import { JwtTokenService } from '../../modules/auth/service/jwt.token.service';
import { RedisService } from '../cache/redis.service';
import { LoggerService } from '../logger/logger.service';
import { MLHealthMonitor } from '../../modules/machine-learning/service/ml-health-monitor.service';

@WebSocketGateway({
  cors: {
    origin: '*',
  },
  // Listen on root namespace
  namespace: '/',
})
export class AppGateway implements OnGatewayConnection, OnGatewayDisconnect {
  @WebSocketServer()
  server!: Server;

  constructor(
    private readonly jwtTokenService: JwtTokenService,
    private readonly redisService: RedisService,
    private readonly logger: LoggerService,
    private readonly mlHealthMonitor: MLHealthMonitor,
  ) {}

  // --- PRESENCE & CONNECTION MANAGEMENT ---
  async handleConnection(client: Socket) {
    try {
      const token = client.handshake.auth.token || client.handshake.query.token;
      if (!token) {
        this.logger.warn(`Client ${client.id} connected without token.`);
        // We might not want to disconnect entirely if some public socket routes exist,
        // but for now, we enforce auth.
        client.disconnect();
        return;
      }

      const payload = await this.jwtTokenService.verifyAccessToken(
        token as string,
      );
      const userId = payload.sub;

      (client as any).userId = userId;

      const key = `online:${userId}`;
      await this.redisService.getClient().incr(key);
      await this.redisService.getClient().expire(key, 86400);

      this.logger.info(`User ${userId} is now online (Socket: ${client.id})`);

      // Send initial ML status to the newly connected client
      client.emit('mlServiceStatus', this.mlHealthMonitor.getMLStatus());
    } catch (error: any) {
      this.logger.error(`AppGateway Connection Error: ${error.message}`);
      client.disconnect();
    }
  }

  @OnEvent('ml.health.status')
  handleMLHealthStatus(event: { available: boolean; reason: string }) {
    if (this.server) {
      this.server.emit('mlServiceStatus', event);
    }
  }

  async handleDisconnect(client: Socket) {
    const userId = (client as any).userId;
    if (userId) {
      const key = `online:${userId}`;
      const count = await this.redisService.getClient().decr(key);
      if (count <= 0) {
        await this.redisService.getClient().del(key);
        this.logger.info(`User ${userId} is now offline`);
      } else {
        this.logger.info(
          `User ${userId} closed a tab. Remaining connections: ${count}`,
        );
      }
    }
  }

  // --- PREDICTION ROOM SUBSCRIPTIONS ---
  @SubscribeMessage('joinPredictionRoom')
  handleJoinRoom(
    @MessageBody() data: { jobId: string },
    @ConnectedSocket() client: Socket,
  ) {
    const { jobId } = data;
    if (jobId) {
      client.join(jobId);
      this.logger.info(`Client ${client.id} joined prediction room ${jobId}`);
      return { status: 'success', message: `Joined room ${jobId}` };
    }
    return { status: 'error', message: 'Missing jobId' };
  }

  // --- BROADCAST EVENTS FROM NEST EVENT EMITTER ---
  @OnEvent(PredictionEvents.STARTED)
  handlePredictionStarted(event: { jobId: string }) {
    this.logger.info(
      `Websocket: broadcasting prediction.started for job ${event.jobId}`,
    );
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'active',
      jobId: event.jobId,
      message: 'Fetching telemetry and running predictions...',
    });
  }

  @OnEvent(PredictionEvents.PROCESSING)
  handlePredictionProcessing(event: { jobId: string; results: any }) {
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'processing',
      jobId: event.jobId,
      progress: event.results,
    });
  }

  @OnEvent(PredictionEvents.COMPLETED)
  handlePredictionCompleted(event: { jobId: string; results: any }) {
    this.logger.info(
      `Websocket: broadcasting prediction.completed for job ${event.jobId}`,
    );
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'completed',
      jobId: event.jobId,
      result: event.results,
    });
  }

  @OnEvent(PredictionEvents.FAILED)
  handlePredictionFailed(event: { jobId: string; results: any }) {
    this.logger.info(
      `Websocket: broadcasting prediction.failed for job ${event.jobId}`,
    );
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'failed',
      jobId: event.jobId,
      error: event.results || 'Model execution failed',
    });
  }

  @OnEvent(PredictionEvents.HIGH_RISK_FARMER_DETECTED)
  handleHighRiskFarmer(event: {
    farmerId: string;
    riskScore: number;
    tenantId: string;
    farmerName: string;
  }) {
    this.logger.info(
      `Websocket: broadcasting high risk farmer detected: ${event.farmerName}`,
    );
    // Broadcast to everyone (or ideally a specific tenant room if one existed)
    this.server.emit('highRiskFarmerDetected', event);
  }
}
