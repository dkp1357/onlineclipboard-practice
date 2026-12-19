# ---------------------------------------------------------------------------
# Online Clipboard - Terraform entry point (one flat module, on purpose).
#
# Every topic lives in its own file so this is easy to read in order:
#   network.tf      VPC, public/private subnets, internet gateway
#   security.tf     security groups (who can talk to whom)
#   secrets.tf      generated DB password stored in SSM Parameter Store
#   database.tf     RDS PostgreSQL
#   redis.tf        ElastiCache Redis
#   s3.tf           clip files bucket + frontend static site bucket
#   ecr.tf          Docker image registry for the backend
#   iam.tf          EC2, ECS, and GitHub Actions roles
#   alb.tf          Application Load Balancer (replaces Caddy's /api proxy)
#   cloudfront.tf   CloudFront in front of S3 + ALB
#   ecs.tf          EC2 instance, ECS cluster, task definition, service
#   outputs.tf      URLs and names you need after `terraform apply`
#
# Start with terraform/README.md for the step-by-step runbook.
# ---------------------------------------------------------------------------

terraform {
  required_version = ">= 1.5"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

provider "aws" {
  region = var.aws_region

  # Every resource that supports tags gets these automatically.
  default_tags {
    tags = {
      Project   = var.project_name
      ManagedBy = "terraform"
    }
  }
}

# Two Availability Zones are enough: an ALB requires at least two subnets in
# different AZs. RDS and Redis are single-node (Multi-AZ off) to keep costs low.
data "aws_availability_zones" "available" {
  state = "available"
}

# Needed for globally unique S3 bucket names (project + account id).
data "aws_caller_identity" "current" {}

# Latest official ECS-optimized Amazon Linux 2023 AMI for x86_64.
# The SSM parameter holds a JSON document; we pull image_id out of it.
data "aws_ssm_parameter" "ecs_ami" {
  name = "/aws/service/ecs/optimized-ami/amazon-linux-2023/recommended"
}

locals {
  name = var.project_name

  azs = slice(data.aws_availability_zones.available.names, 0, 2)

  account_id = data.aws_caller_identity.current.account_id

  ecs_ami_id = jsondecode(data.aws_ssm_parameter.ecs_ami.value).image_id

  # S3 bucket names must be globally unique across all AWS accounts.
  clips_bucket_name    = "${local.name}-clips-${local.account_id}"
  frontend_bucket_name = "${local.name}-frontend-${local.account_id}"
}
