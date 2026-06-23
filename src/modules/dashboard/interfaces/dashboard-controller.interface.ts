import type { FastifyReply } from 'fastify';

export abstract class DashboardController {
  abstract getDashboardStatsReports(response: FastifyReply): Promise<any>;
  abstract getCropHealths(response: FastifyReply): Promise<any>;
  abstract getActiveAlerts(response: FastifyReply): Promise<any>;
  abstract getWeatherToday(response: FastifyReply): Promise<any>;
  abstract getCurrentInterventionsData(response: FastifyReply): Promise<any>;
}
