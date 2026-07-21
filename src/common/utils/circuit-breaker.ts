export class CircuitBreakerException extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'CircuitBreakerException';
  }
}

export class CircuitBreaker {
  private state: 'CLOSED' | 'OPEN' | 'HALF_OPEN' = 'CLOSED';
  private failureCount = 0;
  private successCount = 0;
  private lastStateChange: number = Date.now();

  constructor(
    public readonly name: string,
    private readonly options: {
      failureThreshold?: number;
      cooldownPeriod?: number; // ms
      successThreshold?: number;
      onStateChange?: (name: string, from: string, to: string) => void;
    } = {}
  ) {}

  private get failureThreshold() { return this.options.failureThreshold ?? 5; }
  private get cooldownPeriod() { return this.options.cooldownPeriod ?? 10000; }
  private get successThreshold() { return this.options.successThreshold ?? 2; }

  getState(): 'CLOSED' | 'OPEN' | 'HALF_OPEN' {
    this.checkCooldown();
    return this.state;
  }

  async execute<T>(fn: () => Promise<T>): Promise<T> {
    this.checkCooldown();

    if (this.state === 'OPEN') {
      throw new CircuitBreakerException(`Circuit breaker [${this.name}] is OPEN. Fast-failing request.`);
    }

    try {
      const result = await fn();
      this.onSuccess();
      return result;
    } catch (error) {
      this.onFailure(error);
      throw error;
    }
  }

  private checkCooldown() {
    if (this.state === 'OPEN' && Date.now() - this.lastStateChange > this.cooldownPeriod) {
      this.transitionTo('HALF_OPEN');
    }
  }

  private onSuccess() {
    this.failureCount = 0;
    if (this.state === 'HALF_OPEN') {
      this.successCount++;
      if (this.successCount >= this.successThreshold) {
        this.transitionTo('CLOSED');
      }
    }
  }

  private onFailure(error: any) {
    // If it's a validation error (400), don't count it as a downstream service failure
    if (error.status && error.status >= 400 && error.status < 500 && error.status !== 408) {
      return;
    }

    this.failureCount++;
    if (this.state === 'CLOSED') {
      if (this.failureCount >= this.failureThreshold) {
        this.transitionTo('OPEN');
      }
    } else if (this.state === 'HALF_OPEN') {
      this.transitionTo('OPEN');
    }
  }

  private transitionTo(newState: 'CLOSED' | 'OPEN' | 'HALF_OPEN') {
    const oldState = this.state;
    this.state = newState;
    this.failureCount = 0;
    this.successCount = 0;
    this.lastStateChange = Date.now();

    if (this.options.onStateChange) {
      this.options.onStateChange(this.name, oldState, newState);
    }
  }
}
