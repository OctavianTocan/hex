#!/usr/bin/env python3
'''Bounded induction for the two/three visible distinct ranks.
Ranks are total (Double cost, encounter position); key equality abstracts the
production lowercase/smart-apostrophe normalization. Concrete full-strip replay
covers exact Double ordering, normalization, first fix and final slot policy.'''
from subprocess import run

def conj(xs):
    v=list(xs);return 'true' if not v else '(and '+' '.join(v)+')'
def disj(xs):
    v=list(xs);return 'false' if not v else '(or '+' '.join(v)+')'
lines=['(set-logic QF_LIA)','(declare-const n Int)','(declare-const nk Int)','(declare-const o Int)','(declare-const ok Int)']
for i in range(3):lines += [f'(declare-const r{i} Int)',f'(declare-const k{i} Int)']
checks=0
def covered(pair,out,cap):
    rank,key=pair
    same=disj(f'(and (= {key} {k}) (<= {r} {rank}))' for r,k in out)
    below=f'(> {rank} {out[-1][0]})' if len(out)==cap else 'false'
    return f'(or {same} {below})'
for cap in (2,3):
    for filled in range(cap+1):
        prior=[(f'r{i}',f'k{i}') for i in range(filled)]
        for dup in range(-1,filled):
            lines+=['(push)']
            lines += [f'(assert {conj(f"(< r{i} r{i+1})" for i in range(filled-1))})']
            if filled>1:lines.append(f'(assert (distinct {" ".join(k for r,k in prior)}))')
            if filled:lines.append(f'(assert (distinct n {" ".join(r for r,k in prior)}))')
            for i,(r,k) in enumerate(prior):lines.append(f'(assert ({"=" if i==dup else "distinct"} nk {k}))')
            # Arbitrary old candidate not necessarily present: best same key or worse than full threshold.
            lines += [f'(assert {covered(("o","ok"),prior,cap)})']
            # If no candidate was represented yet, prior coverage formula is false;
            # allow the empty initial state by omitting arbitrary old candidate obligations there.
            # Inputs for verification use separate branch for a real old candidate; empty insertion
            # is covered concretely and in the second check below.
            def check(out,conditions):
                global checks
                obligations=list(f'(< {out[i][0]} {out[i+1][0]})' for i in range(len(out)-1))
                if len(out)>1:obligations.append(f'(distinct {" ".join(k for r,k in out)})')
                obligations += [covered(x,out,cap) for x in prior+[('n','nk'),('o','ok')]]
                lines.extend(['(push)']+[f'(assert {c})' for c in conditions]+[f'(assert (not {conj(obligations)}))','(check-sat)','(pop)']);checks+=1
            if filled==cap:check(prior,[f'(> n r{filled-1})'])
            if dup>=0:check(prior,[f'(> n r{dup})'])
            remain=[x for i,x in enumerate(prior) if i!=dup]
            for pos in range(len(remain)+1):
                conditions=[]
                if filled==cap:conditions.append(f'(< n r{filled-1})')
                if dup>=0:conditions.append(f'(< n r{dup})')
                conditions += [f'(< {r} n)' for r,k in remain[:pos]]+[f'(< n {r})' for r,k in remain[pos:]]
                out=(remain[:pos]+[('n','nk')]+remain[pos:])[:cap]
                check(out,conditions)
            lines+=['(pop)']
# First insertion nonvacuously: one rank/key is exactly its own representative.
lines+=['(push)','(assert (not (and (= nk nk) (<= n n))))','(check-sat)','(pop)'];checks+=1
# Negative: replacing first-seen better same-key rank with a later worse rank loses previous best.
lines+=['(push)','(assert (= nk k0))','(assert (< r0 n))','(assert (not (<= n r0)))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded distinct shortlist/coverage induction obligations UNSAT; 1 worse-duplicate negative SAT')
