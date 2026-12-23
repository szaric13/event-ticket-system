# Alarms on symptoms a user would notice, plus the two silent failures this design can have: an outbox
# that stops draining and messages that land in a dead-letter queue.

resource "aws_sns_topic" "alarms" {
  name              = "${var.name}-alarms"
  kms_master_key_id = var.kms_key_id
}

resource "aws_sns_topic_subscription" "email" {
  count = var.alarm_email == null ? 0 : 1

  topic_arn = aws_sns_topic.alarms.arn
  protocol  = "email"
  endpoint  = var.alarm_email
}

locals {
  actions = [aws_sns_topic.alarms.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_errors" {
  alarm_name          = "${var.name}-server-errors"
  alarm_description   = "Services returned more than 10 server errors in 5 minutes."
  namespace           = "AWS/ApplicationELB"
  metric_name         = "HTTPCode_Target_5XX_Count"
  dimensions          = { LoadBalancer = var.load_balancer_arn_suffix }
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  comparison_operator = "GreaterThanThreshold"
  threshold           = 10
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.actions
  ok_actions          = local.actions
}

resource "aws_cloudwatch_metric_alarm" "no_healthy_tasks" {
  for_each = var.target_group_arn_suffixes

  alarm_name        = "${var.name}-${each.key}-no-healthy-tasks"
  alarm_description = "No ${each.key} task passes its readiness check."
  namespace         = "AWS/ApplicationELB"
  metric_name       = "HealthyHostCount"
  dimensions = {
    LoadBalancer = var.load_balancer_arn_suffix
    TargetGroup  = each.value
  }
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 3
  comparison_operator = "LessThanThreshold"
  threshold           = 1
  treat_missing_data  = "breaching"
  alarm_actions       = local.actions
  ok_actions          = local.actions
}

resource "aws_cloudwatch_metric_alarm" "database_storage" {
  for_each = var.database_identifiers

  alarm_name          = "${var.name}-${each.key}-database-storage"
  alarm_description   = "Less than 2 GiB left on the ${each.key} database."
  namespace           = "AWS/RDS"
  metric_name         = "FreeStorageSpace"
  dimensions          = { DBInstanceIdentifier = each.value }
  statistic           = "Minimum"
  period              = 300
  evaluation_periods  = 2
  comparison_operator = "LessThanThreshold"
  threshold           = 2 * 1024 * 1024 * 1024
  alarm_actions       = local.actions
  ok_actions          = local.actions
}

resource "aws_cloudwatch_metric_alarm" "dead_letters" {
  for_each = var.dead_letter_queues

  alarm_name        = "${var.name}-${each.key}"
  alarm_description = "Messages in ${each.key} were not processed and need attention."
  namespace         = "AWS/AmazonMQ"
  metric_name       = "MessageCount"
  dimensions = {
    Broker      = var.broker_name
    VirtualHost = "/"
    Queue       = each.key
  }
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 1
  comparison_operator = "GreaterThanThreshold"
  threshold           = 0
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.actions
  ok_actions          = local.actions
}

# The relay warns with this prefix whenever it cannot publish. One warning is normal, a run of them is not.
resource "aws_cloudwatch_log_metric_filter" "outbox_failures" {
  name           = "${var.name}-outbox-failures"
  log_group_name = var.booking_log_group_name
  pattern        = "{ $.message = \"Outbox*\" }"

  metric_transformation {
    namespace     = var.name
    name          = "OutboxFailures"
    value         = "1"
    default_value = "0"
  }
}

resource "aws_cloudwatch_metric_alarm" "outbox_failures" {
  alarm_name          = "${var.name}-outbox-failures"
  alarm_description   = "Booking has been unable to publish events for 5 minutes. Expired tickets are not returning to sale."
  namespace           = var.name
  metric_name         = aws_cloudwatch_log_metric_filter.outbox_failures.metric_transformation[0].name
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 5
  comparison_operator = "GreaterThanThreshold"
  threshold           = 0
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.actions
  ok_actions          = local.actions
}
