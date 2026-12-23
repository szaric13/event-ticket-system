# 7. What was left out, and when to reconsider

Each of these solves a real problem that this system does not have yet.

| Left out | Why | Reconsider when |
|---|---|---|
| Circuit breaker | One downstream call, limited to about 6 seconds in the worst case by timeouts and a single retry | Threads pile up during Inventory outages |
| Distributed tracing | Three services, two hops. A correlation ID on every log line and message already links them | A request crosses more services, or latency needs explaining |
| API gateway | The load balancer routes two paths, and each service validates tokens itself | Rate limits or API keys are needed at the edge |
| Shared library | About 150 lines are duplicated (filter, error handler). Sharing them would tie the services' releases together | The copies drift, or a fourth service appears |
| Kafka | No consumer replays history or needs ordering | One does |
| Kubernetes | Three stateless containers | There is a platform team, or a need ECS cannot meet |
