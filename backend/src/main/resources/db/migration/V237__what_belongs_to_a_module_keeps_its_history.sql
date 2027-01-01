-- T411 (docs/modules/organization/modules.md): « module_part » is the same for every company and only a migration writes it; like « permission », each change stays in the history.
select hydra_enable_history('module_part');
