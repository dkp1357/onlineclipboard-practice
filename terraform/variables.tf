# ---------------------------------------------------------------------------
# All knobs in one place. The defaults are the cheapest settings that work
# in ap-south-1 (Mumbai). Override any of them with a terraform.tfvars file.
# ---------------------------------------------------------------------------

variable "aws_region" {
  description = "AWS region to deploy into. If you change this, also change AWS_REGION in .github/workflows/deploy.yml."
  type        = string
  default     = "ap-south-1"
}

variable "project_name" {
  description = "Prefix used in every resource name. If you change this, also change PROJECT_NAME in .github/workflows/deploy.yml."
  type        = string
  default     = "onlineclipboard"
}

variable "instance_type" {
  description = "EC2 instance for the ECS container instance. t3.small (2 vCPU, 2 GB) costs roughly $15/month if left running - destroy when not demoing."
  type        = string
  default     = "t3.small"
}

variable "db_instance_class" {
  description = "RDS instance size."
  type        = string
  default     = "db.t4g.micro"
}

variable "db_name" {
  description = "PostgreSQL database name (Flyway runs the migrations in backend/src/main/resources/db/migration on startup)."
  type        = string
  default     = "ocdb"
}

variable "db_username" {
  description = "PostgreSQL master username."
  type        = string
  default     = "clipadmin"
}

variable "postgres_version" {
  description = "RDS PostgreSQL engine version. Current in ap-south-1 at time of writing: 18.7."
  type        = string
  default     = "18.7"
}

variable "redis_node_type" {
  description = "ElastiCache node size."
  type        = string
  default     = "cache.t4g.micro"
}

variable "redis_version" {
  description = "ElastiCache Redis engine version. Current in ap-south-1 at time of writing: 7.1."
  type        = string
  default     = "7.1"
}

variable "image_tag" {
  description = "Image tag the Terraform-created task definition starts with. GitHub Actions replaces it with the git SHA on every deploy. Never use 'latest'."
  type        = string
  default     = "bootstrap"
}

variable "github_repository" {
  description = "GitHub repository allowed to assume the deploy role (owner/name)."
  type        = string
  default     = "dkp1357/onlineclipboard-practice"
}

variable "github_branch" {
  description = "Branch allowed to deploy."
  type        = string
  default     = "main"
}
