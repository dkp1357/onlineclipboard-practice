# ---------------------------------------------------------------------------
# IAM roles. There are four, and each has one job:
#
#   1. EC2 instance role      - lets the EC2 instance register with ECS and be
#                               reached through SSM Session Manager.
#   2. ECS task execution role - lets ECS itself pull the image from ECR, read
#                               the DB password from SSM, and write logs.
#   3. ECS task role          - lets the application code read/write/delete
#                               file clips in the S3 clips bucket.
#   4. GitHub Actions deploy role - assumed by the workflow through OIDC (no
#                               long-lived AWS keys stored in GitHub).
# ---------------------------------------------------------------------------

# ---- 1. EC2 instance role ---------------------------------------------------

data "aws_iam_policy_document" "ec2_assume_role" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "ec2" {
  name               = "${local.name}-ec2-instance-role"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume_role.json

  tags = { Name = "${local.name}-ec2-instance-role" }
}

# Managed policy that lets the ECS agent register the instance with the cluster.
resource "aws_iam_role_policy_attachment" "ec2_ecs" {
  role       = aws_iam_role.ec2.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonEC2ContainerServiceforEC2Role"
}

# Managed policy for SSM Session Manager (shell access without opening SSH).
resource "aws_iam_role_policy_attachment" "ec2_ssm" {
  role       = aws_iam_role.ec2.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "ec2" {
  name = "${local.name}-ec2-instance-profile"
  role = aws_iam_role.ec2.name

  # Wait for the permissions to exist before the ASG can launch an instance.
  depends_on = [
    aws_iam_role_policy_attachment.ec2_ecs,
    aws_iam_role_policy_attachment.ec2_ssm,
  ]
}

# ---- 2 & 3. ECS task roles --------------------------------------------------

data "aws_iam_policy_document" "ecs_tasks_assume_role" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

# -- Execution role: used by the ECS agent on behalf of the task -------------

resource "aws_iam_role" "ecs_execution" {
  name               = "${local.name}-ecs-execution-role"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume_role.json

  tags = { Name = "${local.name}-ecs-execution-role" }
}

# AWS managed policy: ECR image pull + CloudWatch Logs (logs:CreateLogStream,
# logs:PutLogEvents). This is the standard execution role policy.
resource "aws_iam_role_policy_attachment" "ecs_execution_base" {
  role       = aws_iam_role.ecs_execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

# Lets the ECS agent read the encrypted DB password parameter and inject it
# into the container as DB_PASSWORD (see the `secrets` block in ecs.tf).
data "aws_iam_policy_document" "ecs_execution_ssm" {
  statement {
    sid       = "ReadDbPasswordParameter"
    actions   = ["ssm:GetParameter", "ssm:GetParameters"]
    resources = [aws_ssm_parameter.db_password.arn]
  }
}

resource "aws_iam_role_policy" "ecs_execution_ssm" {
  name   = "${local.name}-ecs-execution-ssm"
  role   = aws_iam_role.ecs_execution.id
  policy = data.aws_iam_policy_document.ecs_execution_ssm.json
}

# -- Task role: used by the application code (S3 file clips) -----------------

resource "aws_iam_role" "ecs_task" {
  name               = "${local.name}-ecs-task-role"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume_role.json

  tags = { Name = "${local.name}-ecs-task-role" }
}

data "aws_iam_policy_document" "ecs_task_s3" {
  statement {
    sid = "CheckBucketExists"
    # HeadBucket (called at startup by S3Config) requires s3:ListBucket.
    actions   = ["s3:ListBucket", "s3:GetBucketLocation"]
    resources = [aws_s3_bucket.clips.arn]
  }

  statement {
    sid       = "ReadWriteDeleteClipObjects"
    actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"]
    resources = ["${aws_s3_bucket.clips.arn}/*"]
  }
}

resource "aws_iam_role_policy" "ecs_task_s3" {
  name   = "${local.name}-ecs-task-s3"
  role   = aws_iam_role.ecs_task.id
  policy = data.aws_iam_policy_document.ecs_task_s3.json
}

# ---- 4. GitHub Actions OIDC deploy role -------------------------------------

resource "aws_iam_openid_connect_provider" "github" {
  url             = "https://token.actions.githubusercontent.com"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = ["6938fd4d98bab03faadb97b34396831e3780aea1", "1c58a3a8518e8759bf075b76b750d4f2df264fcd"]

  tags = { Name = "${local.name}-github-oidc" }
}

locals {
  # The OIDC "sub" claim identifies which GitHub repo/branch may assume the role.
  # - repos created before 15 July 2026 send: repo:OWNER/NAME:ref:refs/heads/BRANCH
  # - repos created after that (this one, Dec 2026) send numeric IDs too:
  #   repo:OWNER@OWNER_ID/NAME@REPO_ID:ref:refs/heads/BRANCH
  # The IDs below are from https://api.github.com/repos/dkp1357/onlineclipboard-practice.
  # If the repo is renamed or forked, update these two subjects.
  github_subject_legacy    = "repo:${var.github_repository}:ref:refs/heads/${var.github_branch}"
  github_subject_immutable = "repo:dkp1357@147722204/onlineclipboard-practice@1484426637:ref:refs/heads/${var.github_branch}"
}

data "aws_iam_policy_document" "github_deploy_assume_role" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringLike"
      variable = "token.actions.githubusercontent.com:sub"
      values   = [local.github_subject_legacy, local.github_subject_immutable]
    }
  }
}

resource "aws_iam_role" "github_deploy" {
  name               = "${local.name}-github-deploy-role"
  assume_role_policy = data.aws_iam_policy_document.github_deploy_assume_role.json

  tags = { Name = "${local.name}-github-deploy-role" }
}

data "aws_iam_policy_document" "github_deploy" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"] # this action does not support resource-level permissions
  }

  statement {
    sid = "PushBackendImage"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages", # used by the workflow to skip pushing an existing SHA tag
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = [aws_ecr_repository.backend.arn]
  }

  statement {
    sid = "RegisterTaskDefinition"
    actions = [
      "ecs:DescribeTaskDefinition",
      "ecs:RegisterTaskDefinition",
    ]
    resources = ["*"] # RegisterTaskDefinition does not support resource-level permissions
  }

  statement {
    sid = "UpdateEcsService"
    actions = [
      "ecs:DescribeServices",
      "ecs:UpdateService",
    ]
    resources = ["arn:aws:ecs:${var.aws_region}:${local.account_id}:service/${aws_ecs_cluster.main.name}/${aws_ecs_service.backend.name}"]
  }

  # Registering a task definition with IAM roles requires iam:PassRole.
  statement {
    sid       = "PassEcsTaskRoles"
    actions   = ["iam:PassRole"]
    resources = [aws_iam_role.ecs_execution.arn, aws_iam_role.ecs_task.arn]

    condition {
      test     = "StringEquals"
      variable = "iam:PassedToService"
      values   = ["ecs-tasks.amazonaws.com"]
    }
  }

  statement {
    sid       = "ListFrontendBucket"
    actions   = ["s3:GetBucketLocation", "s3:ListBucket"]
    resources = [aws_s3_bucket.frontend.arn]
  }

  statement {
    sid       = "UploadFrontendFiles"
    actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:AbortMultipartUpload"]
    resources = ["${aws_s3_bucket.frontend.arn}/*"]
  }

  statement {
    sid       = "FindCloudFrontDistribution"
    actions   = ["cloudfront:ListDistributions"]
    resources = ["*"]
  }

  statement {
    sid       = "InvalidateFrontendCache"
    actions   = ["cloudfront:CreateInvalidation"]
    resources = [aws_cloudfront_distribution.frontend.arn]
  }
}

resource "aws_iam_role_policy" "github_deploy" {
  name   = "${local.name}-github-deploy"
  role   = aws_iam_role.github_deploy.id
  policy = data.aws_iam_policy_document.github_deploy.json
}
