# ---------------------------------------------------------------------------
# Network: one VPC, two public subnets, two private subnets, one IGW.
#
#   public subnets  -> ALB and the ECS EC2 instance. The instance needs
#                      internet outbound to pull images from ECR, register
#                      with ECS/SSM and send logs. Its security group only
#                      accepts inbound traffic from the ALB.
#   private subnets -> RDS Postgres and ElastiCache Redis. No route to the
#                      internet at all.
#
# There is deliberately NO NAT Gateway: it costs roughly $32/month and neither
# RDS nor Redis needs outbound internet.
# ---------------------------------------------------------------------------

resource "aws_vpc" "main" {
  cidr_block           = "10.0.0.0/16"
  enable_dns_support   = true
  enable_dns_hostnames = true # required for RDS/ElastiCache endpoint names to resolve

  tags = { Name = "${local.name}-vpc" }
}

resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id

  tags = { Name = "${local.name}-igw" }
}

resource "aws_subnet" "public" {
  count = 2

  vpc_id                  = aws_vpc.main.id
  cidr_block              = ["10.0.1.0/24", "10.0.2.0/24"][count.index]
  availability_zone       = local.azs[count.index]
  map_public_ip_on_launch = true # the ECS instance needs a public IP for outbound internet

  tags = { Name = "${local.name}-public-${count.index + 1}" }
}

resource "aws_subnet" "private" {
  count = 2

  vpc_id            = aws_vpc.main.id
  cidr_block        = ["10.0.11.0/24", "10.0.12.0/24"][count.index]
  availability_zone = local.azs[count.index]

  tags = { Name = "${local.name}-private-${count.index + 1}" }
}

# Public route table: 0.0.0.0/0 goes to the internet gateway.
resource "aws_route_table" "public" {
  vpc_id = aws_vpc.main.id

  route {
    cidr_block = "0.0.0.0/0"
    gateway_id = aws_internet_gateway.main.id
  }

  tags = { Name = "${local.name}-public-rt" }
}

resource "aws_route_table_association" "public" {
  count = 2

  subnet_id      = aws_subnet.public[count.index].id
  route_table_id = aws_route_table.public.id
}

# Private route table: no routes other than the automatic VPC-local route, so
# nothing in these subnets can reach the internet.
resource "aws_route_table" "private" {
  vpc_id = aws_vpc.main.id

  tags = { Name = "${local.name}-private-rt" }
}

resource "aws_route_table_association" "private" {
  count = 2

  subnet_id      = aws_subnet.private[count.index].id
  route_table_id = aws_route_table.private.id
}
