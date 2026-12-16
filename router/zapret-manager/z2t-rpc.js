/* WRT-Remote z2t: RPC теста стратегий Zapret2 */
var z2tStatus = rpc.declare({ object: 'zapret-manager', method: 'z2t_status', expect: {} });
var z2tStart = rpc.declare({ object: 'zapret-manager', method: 'z2t_start', params: ['mode', 'scope', 'domains'], expect: {} });
var z2tStop = rpc.declare({ object: 'zapret-manager', method: 'z2t_stop', expect: {} });
var z2tApply = rpc.declare({ object: 'zapret-manager', method: 'z2t_apply', params: ['name', 'exclusive'], expect: {} });
var z2tClear = rpc.declare({ object: 'zapret-manager', method: 'z2t_clear', expect: {} });
