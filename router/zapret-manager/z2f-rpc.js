/* WRT-Remote z2f: RPC подбора стратегий Zapret2 */
var z2fStatus = rpc.declare({ object: 'zapret-manager', method: 'z2f_status', expect: {} });
var z2fStart = rpc.declare({ object: 'zapret-manager', method: 'z2f_start', params: ['builtin', 'domains', 'level', 'jobs', 'timeout', 'maxfound'], expect: {} });
var z2fStop = rpc.declare({ object: 'zapret-manager', method: 'z2f_stop', expect: {} });
var z2fApply = rpc.declare({ object: 'zapret-manager', method: 'z2f_apply', params: ['strategy', 'exclusive'], expect: {} });
var z2fRemove = rpc.declare({ object: 'zapret-manager', method: 'z2f_remove', expect: {} });
