# ---------------------------------------------------------------------------
# ElastiCache Redis - single node in the private subnets.
#
# Redis is only a cache / rate-limit store for this app; Postgres is the
# source of truth (see AGENTS.md). No TLS or auth because the backend runs
# with REDIS_SSL=false and the security group already restricts access to
# the ECS instance only.
# ---------------------------------------------------------------------------

resource "aws_elasticache_subnet_group" "main" {
  name       = "${local.name}-redis-subnets"
  subnet_ids = aws_subnet.private[*].id
}

resource "aws_elasticache_replication_group" "redis" {
  replication_group_id = "${local.name}-redis"
  description          = "Redis cache and rate-limit store for Online Clipboard"

  engine                     = "redis"
  engine_version             = var.redis_version
  node_type                  = var.redis_node_type
  num_cache_clusters         = 1
  port                       = 6379
  automatic_failover_enabled = false
  multi_az_enabled           = false

  subnet_group_name          = aws_elasticache_subnet_group.main.name
  security_group_ids         = [aws_security_group.redis.id]
  at_rest_encryption_enabled = true
  transit_encryption_enabled = false # the backend uses REDIS_SSL=false

  apply_immediately = true

  tags = { Name = "${local.name}-redis" }
}
