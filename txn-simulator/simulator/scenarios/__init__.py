"""Fraud scenarios. Each module exposes NAME (== the rule code it should
trigger, so evaluation can match label to rule) and build()."""
from . import (collect_spam, impossible_travel, mule_fan_in, new_device_high_amount, odd_hour,
               round_amount, velocity)

SCENARIOS = {
    m.NAME: m for m in (velocity, mule_fan_in, impossible_travel, new_device_high_amount,
                        odd_hour, round_amount, collect_spam)
}
