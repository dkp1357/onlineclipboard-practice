# ---------------------------------------------------------------------------
# ECS on a single EC2 instance.
#
#   Auto Scaling Group (1 x t3.small)  ->  registers with the ECS cluster
#   ECS service (desired 0 at first)   ->  runs 1 backend task, target group
#
# The first GitHub Actions deploy pushes a real image to ECR, registers a new
# task definition revision, and sets desired_count to 1. Until then there is
# deliberately no task trying to start (the :bootstrap image does not exist).
# ---------------------------------------------------------------------------

resource "aws_cloudwatch_log_group" "backend" {
  name              = "/ecs/${local.name}-backend"
  retention_in_days = 14 # logs are small; 14 days keeps cost/knowledge reasonable

  tags = { Name = "${local.name}-backend-logs" }
}

resource "aws_ecs_cluster" "main" {
  name = "${local.name}-cluster"

  setting {
    name  = "containerInsights"
    value = "disabled" # Container Insights adds CloudWatch costs; not needed for a demo
  }

  tags = { Name = "${local.name}-cluster" }
}

# ---- EC2 capacity: one t3.small instance ------------------------------------

resource "aws_launch_template" "ecs" {
  name_prefix   = "${local.name}-ecs-"
  image_id      = local.ecs_ami_id
  instance_type = var.instance_type

  iam_instance_profile {
    arn = aws_iam_instance_profile.ec2.arn
  }

  vpc_security_group_ids = [aws_security_group.ecs.id]

  metadata_options {
    http_tokens = "required" # IMDSv2 only (security best practice)
  }

  # IMPORTANT: do not run `systemctl restart ecs` here. ecs.service is ordered
  # After=cloud-final.service (the unit that runs this script), so restarting
  # it from here deadlocks cloud-init and the ECS agent never starts.
  # Writing ecs.config is enough: the ECS agent starts automatically once
  # cloud-final finishes and reads the cluster name from this file.
  user_data = base64encode(join("\n", [
    "#!/bin/bash",
    "# Register this instance with the ECS cluster.",
    "echo \"ECS_CLUSTER=${aws_ecs_cluster.main.name}\" >> /etc/ecs/ecs.config",
    "# The AMI ships with the SSM agent; make sure it is enabled for Session Manager.",
    "systemctl enable --now amazon-ssm-agent || true",
  ]))

  tag_specifications {
    resource_type = "instance"

    tags = {
      Name    = "${local.name}-ecs"
      Project = var.project_name
    }
  }

  tags = { Name = "${local.name}-ecs-launch-template" }

  lifecycle { create_before_destroy = true }
}

resource "aws_autoscaling_group" "ecs" {
  name = "${local.name}-ecs-asg"

  vpc_zone_identifier = aws_subnet.public[*].id
  desired_capacity    = 1
  min_size            = 1
  max_size            = 1
  force_delete        = true # `terraform destroy` removes the instance with the group

  launch_template {
    id      = aws_launch_template.ecs.id
    version = aws_launch_template.ecs.latest_version
  }

  tag {
    key                 = "Name"
    value               = "${local.name}-ecs"
    propagate_at_launch = true
  }
}

# ---- Task definition: the backend container ---------------------------------

resource "aws_ecs_task_definition" "backend" {
  family                   = "${local.name}-backend"
  requires_compatibilities = ["EC2"]
  network_mode             = "bridge"

  # Execution role = ECS agent (ECR pull, SSM secret, logs).
  # Task role      = application code (S3 file clips).
  execution_role_arn = aws_iam_role.ecs_execution.arn
  task_role_arn      = aws_iam_role.ecs_task.arn

  container_definitions = jsonencode([
    {
      name      = "backend"
      image     = "${aws_ecr_repository.backend.repository_url}:${var.image_tag}"
      essential = true

      # Container size: fits comfortably on the t3.small (2 GB RAM).
      cpu    = 512
      memory = 1024

      portMappings = [
        {
          containerPort = 8080
          hostPort      = 0 # 0 = ECS picks a free port in 32768-60999; the ALB targets it
          protocol      = "tcp"
        }
      ]

      # Non-secret configuration. Names match backend/src/main/resources/application.yaml.
      environment = [
        { name = "SERVER_PORT", value = "8080" },

        # PostgreSQL (the password is injected from SSM below, never stored here)
        { name = "DB_HOST", value = aws_db_instance.postgres.address },
        { name = "DB_PORT", value = "5432" },
        { name = "DB_NAME", value = var.db_name },
        { name = "DB_USER", value = var.db_username },

        # Redis
        { name = "REDIS_HOST", value = aws_elasticache_replication_group.redis.primary_endpoint_address },
        { name = "REDIS_PORT", value = "6379" },
        { name = "REDIS_SSL", value = "false" },

        # S3: an EMPTY endpoint tells S3Config to use real AWS S3 with the
        # task role credentials (instead of the local MiniStack default).
        { name = "S3_ENDPOINT", value = "" },
        { name = "S3_REGION", value = var.aws_region },
        { name = "S3_BUCKET", value = aws_s3_bucket.clips.bucket },
        { name = "S3_PATH_STYLE", value = "false" },
        { name = "S3_CREATE_BUCKET", value = "false" }, # Terraform created the bucket

        # The browser origin is the CloudFront domain.
        { name = "CORS_ALLOWED_ORIGINS", value = "https://${aws_cloudfront_distribution.frontend.domain_name}" },
      ]

      # Secrets injected straight into the container environment by ECS.
      secrets = [
        {
          name      = "DB_PASSWORD"
          valueFrom = aws_ssm_parameter.db_password.arn
        }
      ]

      logConfiguration = {
        logDriver = "awslogs"
        options = {
          "awslogs-group"         = aws_cloudwatch_log_group.backend.name
          "awslogs-region"        = var.aws_region
          "awslogs-stream-prefix" = "backend"
        }
      }

      # ECS marks the task unhealthy (and the circuit breaker rolls back) if
      # Spring Boot stops answering the actuator health endpoint.
      healthCheck = {
        command     = ["CMD-SHELL", "curl -fsS http://localhost:8080/actuator/health || exit 1"]
        interval    = 30
        timeout     = 5
        retries     = 3
        startPeriod = 90 # allows time for Flyway migrations + Spring startup
      }
    }
  ])

  tags = { Name = "${local.name}-backend" }
}

# ---- Service: keeps one task running behind the ALB -------------------------

resource "aws_ecs_service" "backend" {
  name    = "${local.name}-backend"
  cluster = aws_ecs_cluster.main.id

  task_definition = aws_ecs_task_definition.backend.arn
  launch_type     = "EC2"

  # Stays at 0 until CI/CD pushes the first image (see terraform/README.md).
  desired_count = 0

  # Single instance: stop the old task, then start the new one.
  deployment_minimum_healthy_percent = 0
  deployment_maximum_percent         = 100

  # If a new revision never becomes healthy (ALB health check / container
  # health check), ECS automatically rolls back to the previous revision.
  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.backend.arn
    container_name   = "backend"
    container_port   = 8080
  }

  # Give Flyway + Spring Boot time to start before the ALB check counts.
  health_check_grace_period_seconds = 90

  lifecycle {
    # GitHub Actions registers new task definition revisions and updates this
    # service (including desired_count = 1). Terraform must not undo those.
    ignore_changes = [task_definition, desired_count]
  }

  tags = { Name = "${local.name}-backend" }
}
