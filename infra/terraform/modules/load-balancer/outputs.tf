output "dns_name" {
  value = aws_lb.this.dns_name
}

output "arn_suffix" {
  value = aws_lb.this.arn_suffix
}

output "target_groups" {
  # Read through the listener rule: ECS rejects a target group that no listener uses yet.
  value = {
    for name, rule in aws_lb_listener_rule.this : name => {
      arn        = rule.action[0].target_group_arn
      arn_suffix = aws_lb_target_group.this[name].arn_suffix
    }
  }
}
