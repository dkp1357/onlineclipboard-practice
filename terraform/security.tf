# ---------------------------------------------------------------------------
# Security groups: only the traffic each hop actually needs.
#
#   Internet --80--> ALB --32768-60999--> ECS instance (backend container)
#   ECS instance --5432--> RDS
#   ECS instance --6379--> Redis
#   ECS instance --443--> AWS APIs (ECR, SSM, CloudWatch Logs, S3)
#
# There is NO SSH port open anywhere. To get a shell on the instance, use
# SSM Session Manager: aws ssm start-session --target <instance-id>
#
# Each security group is created with `egress = []` so AWS does not add the
# default allow-all-outbound rule; only the rules written below exist. The
# `ignore_changes = [egress]` lifecycle rule keeps Terraform from revoking
# those separate egress rules on later applies.
# ---------------------------------------------------------------------------

# ---- Application Load Balancer ---------------------------------------------
resource "aws_security_group" "alb" {
  name_prefix = "${local.name}-alb-"
  description = "Public ALB: HTTP in, forwards to the ECS backend only"
  vpc_id      = aws_vpc.main.id

  egress = []

  tags = { Name = "${local.name}-alb-sg" }

  # `egress = []` stops AWS creating the default allow-all egress rule, and
  # the real egress rules are the aws_vpc_security_group_egress_rule resources
  # below. Without ignore_changes, a later `terraform apply` sees those separate
  # rules as drift from `egress = []` and revokes every one of them.
  lifecycle {
    create_before_destroy = true
    ignore_changes        = [egress]
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_http" {
  security_group_id = aws_security_group.alb.id
  description       = "HTTP from anywhere (CloudFront and direct testing)"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_egress_rule" "alb_to_ecs" {
  security_group_id            = aws_security_group.alb.id
  description                  = "Forward requests to the backend dynamic host port range"
  referenced_security_group_id = aws_security_group.ecs.id
  ip_protocol                  = "tcp"
  from_port                    = 32768
  to_port                      = 60999
}

# ---- ECS EC2 instance ------------------------------------------------------
resource "aws_security_group" "ecs" {
  name_prefix = "${local.name}-ecs-"
  description = "ECS instance: app reachable only from the ALB; outbound to AWS services, RDS and Redis"
  vpc_id      = aws_vpc.main.id

  egress = []

  tags = { Name = "${local.name}-ecs-sg" }

  # `egress = []` stops AWS creating the default allow-all egress rule, and
  # the real egress rules are the aws_vpc_security_group_egress_rule resources
  # below. Without ignore_changes, a later `terraform apply` sees those separate
  # rules as drift from `egress = []` and revokes every one of them.
  lifecycle {
    create_before_destroy = true
    ignore_changes        = [egress]
  }
}

resource "aws_vpc_security_group_ingress_rule" "ecs_from_alb" {
  security_group_id            = aws_security_group.ecs.id
  description                  = "Backend dynamic host ports only from the ALB"
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = 32768
  to_port                      = 60999
}

resource "aws_vpc_security_group_egress_rule" "ecs_https" {
  security_group_id = aws_security_group.ecs.id
  description       = "HTTPS out: ECR image pulls, SSM, CloudWatch Logs, S3"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_egress_rule" "ecs_dns_udp" {
  security_group_id = aws_security_group.ecs.id
  description       = "DNS queries to the VPC resolver (VPC CIDR base + 2)"
  cidr_ipv4         = "10.0.0.2/32"
  ip_protocol       = "udp"
  from_port         = 53
  to_port           = 53
}

resource "aws_vpc_security_group_egress_rule" "ecs_dns_tcp" {
  security_group_id = aws_security_group.ecs.id
  description       = "DNS queries over TCP to the VPC resolver"
  cidr_ipv4         = "10.0.0.2/32"
  ip_protocol       = "tcp"
  from_port         = 53
  to_port           = 53
}

resource "aws_vpc_security_group_egress_rule" "ecs_ntp" {
  security_group_id = aws_security_group.ecs.id
  description       = "Time sync with the Amazon Time Sync Service"
  cidr_ipv4         = "169.254.169.123/32"
  ip_protocol       = "udp"
  from_port         = 123
  to_port           = 123
}

resource "aws_vpc_security_group_egress_rule" "ecs_to_rds" {
  security_group_id            = aws_security_group.ecs.id
  description                  = "PostgreSQL"
  referenced_security_group_id = aws_security_group.rds.id
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

resource "aws_vpc_security_group_egress_rule" "ecs_to_redis" {
  security_group_id            = aws_security_group.ecs.id
  description                  = "Redis"
  referenced_security_group_id = aws_security_group.redis.id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}

# ---- RDS PostgreSQL --------------------------------------------------------
resource "aws_security_group" "rds" {
  name_prefix = "${local.name}-rds-"
  description = "Postgres: only reachable from the ECS instance"
  vpc_id      = aws_vpc.main.id

  # No egress rules needed: security groups are stateful, replies to accepted
  # connections (and database responses) are allowed automatically.
  egress = []

  tags = { Name = "${local.name}-rds-sg" }

  # `egress = []` stops AWS creating the default allow-all egress rule, and
  # the real egress rules are the aws_vpc_security_group_egress_rule resources
  # below. Without ignore_changes, a later `terraform apply` sees those separate
  # rules as drift from `egress = []` and revokes every one of them.
  lifecycle {
    create_before_destroy = true
    ignore_changes        = [egress]
  }
}

resource "aws_vpc_security_group_ingress_rule" "rds_from_ecs" {
  security_group_id            = aws_security_group.rds.id
  description                  = "Postgres from the ECS instance"
  referenced_security_group_id = aws_security_group.ecs.id
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

# ---- ElastiCache Redis -----------------------------------------------------
resource "aws_security_group" "redis" {
  name_prefix = "${local.name}-redis-"
  description = "Redis: only reachable from the ECS instance"
  vpc_id      = aws_vpc.main.id

  egress = []

  tags = { Name = "${local.name}-redis-sg" }

  # `egress = []` stops AWS creating the default allow-all egress rule, and
  # the real egress rules are the aws_vpc_security_group_egress_rule resources
  # below. Without ignore_changes, a later `terraform apply` sees those separate
  # rules as drift from `egress = []` and revokes every one of them.
  lifecycle {
    create_before_destroy = true
    ignore_changes        = [egress]
  }
}

resource "aws_vpc_security_group_ingress_rule" "redis_from_ecs" {
  security_group_id            = aws_security_group.redis.id
  description                  = "Redis from the ECS instance"
  referenced_security_group_id = aws_security_group.ecs.id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}
