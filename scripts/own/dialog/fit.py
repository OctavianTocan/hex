import os, numpy as np, struct
from sklearn.ensemble import HistGradientBoostingClassifier
from pathlib import Path
assets=Path(os.environ['assets'])/'nets'
# Counts of incorrect first proposals on the previous predictor's calibration
# subset. Leave seven percent of headroom. Never select cutoffs on held data.
budgets = {'en': 4682, 'es': 1208, 'fr': 1672, 'de': 383, 'pt': 650}
for lang,bad in budgets.items():
    f=np.fromfile(Path(os.environ['data'])/f'{lang}.dev.rows', dtype='>i4').reshape(-1,29)
    X=f[:,4:].view('>f4').astype(float)
    y=f[:,3]
    hold=f[:,0]%4==0
    model=HistGradientBoostingClassifier(max_iter=70,max_leaf_nodes=15,min_samples_leaf=65,learning_rate=.13,l2_regularization=1.5,early_stopping=False,random_state=8)
    model.fit(X[~hold],y[~hold])
    conf=model.predict_proba(X[hold])[:,1]
    sub=f[hold]
    x=sub[:,1]; k=X[hold,0].astype(int);r=X[hold,4].astype(int)
    # Discount tiny completions. Among candidates at the same tap,
    # choose the largest expected saving that clears the confidence floor.
    merit=conf*np.minimum(1.,.72+.04*r)
    def score(cut):
        ok=np.flatnonzero(merit>=cut/1000.)
        gain=hits=miss=stop=0
        ok=ok[np.lexsort((-conf[ok]*(r[ok]-1),k[ok],x[ok]))]
        seen=-1
        for i in ok:
            a=x[i]
            if a==seen:continue
            seen=a
            if a+k[i]<stop:continue
            if sub[i,3]:
                gain+=r[i]-1;hits+=1;stop=a+k[i]+r[i]
            else:miss+=1
        return gain,hits,miss
    lo,hi=0,1000
    while lo+1<hi:
        mid=(lo+hi)//2
        if score(mid)[2]>bad*.93:lo=mid
        else:hi=mid
    print(lang,len(X),'prior errors',bad,'threshold',hi,'new',score(hi),'ceiling',int(np.maximum.reduceat(np.maximum(0,(r-1)*sub[:,3]),np.r_[0,np.flatnonzero(np.diff(x))+1]).sum()),flush=True)
    with (assets/f'rank-{lang}.bin').open('wb') as out:
        out.write(struct.pack('>ifi',hi,model._baseline_prediction.item(),model.n_iter_))
        for tree, in model._predictors:
            out.write(struct.pack('>i',len(tree.nodes)))
            for nd in tree.nodes:
                out.write(struct.pack('>ifii',-1 if nd['is_leaf'] else nd['feature_idx'],nd['value'] if nd['is_leaf'] else nd['num_threshold'],nd['left'],nd['right']))
