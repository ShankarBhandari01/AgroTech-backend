import {
  WebSocketGateway,
  WebSocketServer,
  SubscribeMessage,
  MessageBody,
  ConnectedSocket,
} from '@nestjs/websockets';
import { Server, Socket } from 'socket.io';
import { OnEvent } from '@nestjs/event-emitter';
import { PredictionEvents } from '../../../common/events/prediction.events';
import { LoggerService } from '../../../infrastructure/logger/logger.service';

@WebSocketGateway({
  cors: {
    origin: '*',
  },
  namespace: 'prediction',
})
export class PredictionGateway {
  @WebSocketServer()
  server!: Server;

  constructor(private readonly logger: LoggerService) {}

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

  @OnEvent(PredictionEvents.STARTED)
  handlePredictionStarted(event: { jobId: string }) {
    this.logger.info(`Websocket: broadcasting prediction.started for job ${event.jobId}`);
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'active',
      jobId: event.jobId,
      message: 'Fetching weather telemetry and running predictions...',
    });
  }

  @OnEvent(PredictionEvents.PROCESSING)
  handlePredictionProcessing(event: { jobId: string; results: any }) {
    this.logger.info(`Websocket: broadcasting prediction.processing for job ${event.jobId}`);
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'processing',
      jobId: event.jobId,
      progress: event.results,
    });
  }

  @OnEvent(PredictionEvents.COMPLETED)
  handlePredictionCompleted(event: { jobId: string; results: any }) {
    this.logger.info(`Websocket: broadcasting prediction.completed for job ${event.jobId}`);
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'completed',
      jobId: event.jobId,
      result: event.results,
    });
  }

  @OnEvent(PredictionEvents.FAILED)
  handlePredictionFailed(event: { jobId: string; results: any }) {
    this.logger.info(`Websocket: broadcasting prediction.failed for job ${event.jobId}`);
    this.server.to(event.jobId).emit('predictionStatus', {
      status: 'failed',
      jobId: event.jobId,
      error: event.results || 'Model execution failed',
    });
  }
}
