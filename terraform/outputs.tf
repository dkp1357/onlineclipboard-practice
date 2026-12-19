# ---------------------------------------------------------------------------
# Values printed after `terraform apply`.
# ---------------------------------------------------------------------------

output "app_url" {
  description = "Open this in a browser: CloudFront HTTPS URL for the frontend and /api/*"
  value       = "https://${aws_cloudfront_distribution.frontend.domain_name}"
}

output "alb_dns_name" {
  description = "Direct ALB DNS name (HTTP only; /api/* works, everything else returns 404)"
  value       = aws_lb.api.dns_name
}

output "github_actions_deploy_role_arn" {
  description = "Copy this into the GitHub repository variable AWS_DEPLOY_ROLE_ARN"
  value       = aws_iam_role.github_deploy.arn
}

output "ecr_repository_url" {
  description = "Backend image repository (images are tagged with the git commit SHA)"
  value       = aws_ecr_repository.backend.repository_url
}

output "ecs_cluster_name" {
  value = aws_ecs_cluster.main.name
}

output "ecs_service_name" {
  value = aws_ecs_service.backend.name
}

output "ecs_task_definition_family" {
  value = aws_ecs_task_definition.backend.family
}

output "frontend_bucket_name" {
  value = aws_s3_bucket.frontend.bucket
}

output "clips_bucket_name" {
  value = aws_s3_bucket.clips.bucket
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.frontend.id
}

output "rds_endpoint" {
  value = aws_db_instance.postgres.address
}

output "redis_endpoint" {
  value = aws_elasticache_replication_group.redis.primary_endpoint_address
}

output "ssm_db_password_parameter" {
  description = "SSM parameter holding the DB password (injected into the container as DB_PASSWORD)"
  value       = aws_ssm_parameter.db_password.name
}
