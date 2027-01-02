export declare const ssoEnabled: boolean
export declare function startSso(client: 'blog' | 'admin'): Promise<void>
export declare function finishSso(client: 'blog' | 'admin'): Promise<any>
export declare function exitSso(client: 'blog' | 'admin'): boolean
